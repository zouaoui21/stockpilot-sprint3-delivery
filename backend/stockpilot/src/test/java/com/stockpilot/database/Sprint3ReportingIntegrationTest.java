package com.stockpilot.database;

import com.stockpilot.activity.ActivityLogListener;
import com.stockpilot.command.CommandExecutor;
import com.stockpilot.dashboard.DashboardFacade;
import com.stockpilot.dashboard.DashboardSummary;
import com.stockpilot.inventory.LowStockObserver;
import com.stockpilot.inventory.StockEventPublisher;
import com.stockpilot.inventory.WeightedAverageCostStrategy;
import com.stockpilot.model.ActivityLogEntry;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.PurchaseOrderLine;
import com.stockpilot.model.SaleLine;
import com.stockpilot.notification.NotificationFactory;
import com.stockpilot.report.GrossProfitReportGenerator;
import com.stockpilot.report.PurchasesReportGenerator;
import com.stockpilot.report.ReportTable;
import com.stockpilot.report.ReportType;
import com.stockpilot.report.SalesReportGenerator;
import com.stockpilot.report.StockValuationReportGenerator;
import com.stockpilot.report.ReportPeriod;
import com.stockpilot.repository.*;
import com.stockpilot.repository.ReportRepository.SalesTotals;
import com.stockpilot.security.AccessDeniedException;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Sprint 3 against a real database: runs the order, receipt, sale and return journey of the specification, then
 * checks the reports, the activity log and the dashboard against figures worked out by hand.
 * Report totals cover every row in the period, so the test compares before/after differences and looks up its own
 * products by their unique SKU. Run with -Dstockpilot.db.integration=true against a disposable database.
 */
@EnabledIfSystemProperty(named = "stockpilot.db.integration", matches = "true")
class Sprint3ReportingIntegrationTest {
    private ConnectionProvider connections;
    private TransactionManager transactions;
    private SessionContext session;
    private InventoryService inventory;
    private PurchaseOrderService purchasing;
    private SalesService sales;
    private ReturnService returns;
    private NotificationService notifications;
    private ActivityLogService activityLog;
    private ReportService reports;
    private DashboardFacade dashboard;
    private JdbcReportRepository reportData;

    private long userId;
    private String username;
    private String supplierName;
    private long supplierId;
    private long warehouse;
    private long productA;
    private long productB;
    private String suffix;

    @BeforeEach
    void setUp() throws Exception {
        connections = new DriverManagerConnectionProvider(DatabaseConfig.load());
        transactions = new TransactionManager(connections);
        new DatabaseInitializer(connections, transactions).initialize();
        suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        username = "s3_" + suffix;
        try (Connection c = connections.getConnection();
             PreparedStatement s = c.prepareStatement(
                     "INSERT INTO users (username, password_hash, first_name, last_name, active, approved) VALUES (?, 'x', 'Test', 'Manager', TRUE, TRUE)",
                     java.sql.Statement.RETURN_GENERATED_KEYS)) {
            s.setString(1, username);
            s.executeUpdate();
            try (ResultSet keys = s.getGeneratedKeys()) {
                keys.next();
                userId = keys.getLong(1);
            }
        }
        session = new SessionContext();
        session.signIn(new AuthenticatedUser(userId, username, "Test", "Manager", Set.of("ADMIN"), allPermissions()));

        LookupRepository lookups = new JdbcLookupRepository();
        NotificationRepository notificationRepository = new JdbcNotificationRepository();
        NotificationFactory factory = new NotificationFactory();
        StockEventPublisher publisher = new StockEventPublisher();
        publisher.subscribe(new LowStockObserver(factory, notificationRepository));
        CommandExecutor executor = new CommandExecutor(transactions, session);
        inventory = new InventoryService(new JdbcInventoryRepository(), new WeightedAverageCostStrategy(), publisher,
                connections, transactions, session);
        JdbcPurchasingRepository purchasingRepository = new JdbcPurchasingRepository();
        JdbcSalesRepository salesRepository = new JdbcSalesRepository();
        JdbcOperationsRepository operations = new JdbcOperationsRepository();
        purchasing = new PurchaseOrderService(purchasingRepository, lookups, inventory, executor, factory,
                notificationRepository, connections, transactions, session, Clock.systemDefaultZone());
        sales = new SalesService(salesRepository, lookups, inventory, executor, connections, transactions, session);
        returns = new ReturnService(operations, salesRepository, purchasingRepository, inventory, executor, connections,
                transactions, session);
        notifications = new NotificationService(notificationRepository, connections, transactions, session);
        ReferenceDataService referenceData = new ReferenceDataService(new JdbcReferenceDataRepository(connections),
                connections, transactions, session);

        // ---- Sprint 3 wiring, exactly as StockPilotApplication does it
        activityLog = new ActivityLogService(new JdbcActivityLogRepository(), connections, transactions, session);
        executor.addListener(new ActivityLogListener(activityLog));
        purchasing.setActivityRecorder(activityLog);
        reportData = new JdbcReportRepository();
        reports = new ReportService(List.of(new SalesReportGenerator(reportData),
                new PurchasesReportGenerator(reportData), new GrossProfitReportGenerator(reportData),
                new StockValuationReportGenerator(reportData)), connections, transactions, session);
        dashboard = new DashboardFacade(inventory, notifications, new JdbcDashboardRepository(), connections,
                transactions, session, Clock.systemDefaultZone());

        long category = referenceData.saveCategory(null, new CategoryInput(null, "S3 cat " + suffix, null));
        supplierName = "S3 supplier " + suffix;
        supplierId = referenceData.saveSupplier(null, new SupplierInput(supplierName, null, null, null));
        warehouse = referenceData.saveWarehouse(null, new WarehouseInput("M" + suffix, "Main " + suffix, null));
        productA = referenceData.saveProduct(null, new ProductInput("A" + suffix, null, "Widget " + suffix, null,
                category, new BigDecimal("20.000")));
        productB = referenceData.saveProduct(null, new ProductInput("B" + suffix, null, "Gadget " + suffix, null,
                category, new BigDecimal("5.500")));
    }

    @AfterEach
    void cleanUp() {
        // The test database is disposable; rows use unique codes so reruns never clash.
        session.signOut();
    }

    private SalesTotals salesTotalsToday() throws Exception {
        ReportPeriod today = new ReportPeriod(LocalDate.now(), LocalDate.now());
        try (Connection c = connections.getConnection()) {
            return reportData.salesTotals(c, today);
        }
    }

    private static void assertAmount(String expected, BigDecimal actual, String message) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), message + " (was " + actual + ")");
    }

    private static List<String> rowFor(ReportTable table, String firstCell) {
        return table.rows().stream().filter(row -> row.get(0).equals(firstCell)).findFirst()
                .orElseThrow(() -> new AssertionError("No row starting with " + firstCell));
    }

    @Test
    void reportsActivityLogAndDashboardAgreeWithTheJourneyOfTheSpecification() throws Exception {
        SalesTotals before = salesTotalsToday();

        // ---- journey: order 50 A at 10.00 and 20 B at 2.00, approve, receive, invoice
        DocumentId order = purchasing.createDraft(new PurchaseOrderInput(supplierId, warehouse, null, "Sprint 3 journey",
                List.of(new PurchaseOrderLineInput(productA, 50, new BigDecimal("10.00")),
                        new PurchaseOrderLineInput(productB, 20, new BigDecimal("2.00")))));
        purchasing.submit(order.id());
        purchasing.approve(order.id());
        PurchaseOrderLine lineA = purchasing.lines(order.id()).stream().filter(l -> l.productId() == productA).findFirst().orElseThrow();
        PurchaseOrderLine lineB = purchasing.lines(order.id()).stream().filter(l -> l.productId() == productB).findFirst().orElseThrow();
        assertThrows(BusinessRuleException.class, () -> purchasing.receive(order.id(),
                List.of(new ReceiptLineInput(lineA.id(), 51, null)), null), "over-receiving must fail");
        purchasing.receive(order.id(), List.of(new ReceiptLineInput(lineA.id(), 50, null),
                new ReceiptLineInput(lineB.id(), 20, null)), "Single delivery");
        purchasing.recordSupplierInvoice(new SupplierInvoiceInput(supplierId, order.id(), "SUP-" + suffix,
                LocalDate.now(), new BigDecimal("540.000")));

        // ---- sale of 12 A (20.000) and 4 B (5.500), then a customer return: 2 restocked, 1 damaged
        var sale = sales.completeSale(new SaleInput(warehouse, null,
                List.of(new ProductQuantity(productA, 12), new ProductQuantity(productB, 4))));
        SaleLine soldA = sales.saleLines(sale.sale().id()).stream().filter(l -> l.productId() == productA)
                .findFirst().orElseThrow();
        returns.createCustomerReturn(new CustomerReturnInput(sale.sale().id(), "Wrong size",
                List.of(new CustomerReturnLineInput(soldA.id(), 2, true))));
        returns.createCustomerReturn(new CustomerReturnInput(sale.sale().id(), "Damaged",
                List.of(new CustomerReturnLineInput(soldA.id(), 1, false))));

        LocalDate today = LocalDate.now();

        // ---- sales report: this test's products, worked out by hand
        ReportTable salesReport = reports.generate(ReportType.SALES, today, today);
        assertEquals(List.of("A" + suffix, "Widget " + suffix, "12", "240.000", "120.000", "120.000"),
                rowFor(salesReport, "A" + suffix));
        assertEquals(List.of("B" + suffix, "Gadget " + suffix, "4", "22.000", "8.000", "14.000"),
                rowFor(salesReport, "B" + suffix));

        // ---- gross profit: differences caused by this journey
        SalesTotals after = salesTotalsToday();
        assertAmount("262.000", after.revenue().subtract(before.revenue()), "revenue 12x20 + 4x5.5");
        assertAmount("128.000", after.costOfGoodsSold().subtract(before.costOfGoodsSold()), "cost 12x10 + 4x2");
        assertAmount("60.000", after.refunds().subtract(before.refunds()), "3 returned units refunded at 20");
        assertAmount("20.000", after.restockedReturnCost().subtract(before.restockedReturnCost()),
                "only the 2 restocked units go back at cost 10");
        assertEquals(before.salesCount() + 1, after.salesCount());
        ReportTable profit = reports.generate(ReportType.GROSS_PROFIT, today, today);
        assertEquals("Gross profit", rowFor(profit, "Gross profit").get(0));

        // ---- purchases report: one receipt of 70 units worth 50x10 + 20x2
        ReportTable purchases = reports.generate(ReportType.PURCHASES, today, today);
        assertEquals(List.of(supplierName, "1", "70", "540.000"), rowFor(purchases, supplierName));

        // ---- stock valuation: A 40 units at 10, B 16 units at 2
        ReportTable stock = reports.generate(ReportType.STOCK_VALUATION, null, null);
        assertEquals(List.of("A" + suffix, "Widget " + suffix, "M" + suffix, "40", "10.0000", "400.000"),
                rowFor(stock, "A" + suffix));
        assertEquals("32.000", rowFor(stock, "B" + suffix).get(5));

        // ---- activity log: one line per sensitive operation, none for the refused receipt
        List<ActivityLogEntry> log = activityLog.entries(new ActivityLogFilter(null, null, username, null));
        List<String> actions = log.stream().map(ActivityLogEntry::actionType).toList();
        assertEquals(1, actions.stream().filter("GOODS_RECEIPT_CREATE"::equals).count(), "refused receipt is not logged");
        assertEquals(1, actions.stream().filter("SALE_COMPLETE"::equals).count());
        assertEquals(2, actions.stream().filter("CUSTOMER_RETURN_CREATE"::equals).count());
        assertTrue(actions.containsAll(List.of("PURCHASE_ORDER_SUBMITTED", "PURCHASE_ORDER_APPROVED",
                "SUPPLIER_INVOICE_CREATE")), "order lifecycle and supplier invoice are logged: " + actions);
        assertTrue(log.stream().allMatch(e -> e.username().equals(username)));
        assertTrue(log.stream().filter(e -> e.actionType().equals("SALE_COMPLETE"))
                .anyMatch(e -> e.description().contains(sale.invoice().number())));
        assertTrue(log.get(0).createdAt().compareTo(log.get(log.size() - 1).createdAt()) >= 0, "newest first");
        List<ActivityLogEntry> byText = activityLog.entries(new ActivityLogFilter(null, null, username, "SALE_COMPLETE"));
        assertEquals(1, byText.size());
        assertTrue(activityLog.entries(new ActivityLogFilter(today.plusDays(1), null, username, null)).isEmpty());

        // ---- dashboard
        DashboardSummary summary = dashboard.summary();
        assertTrue(summary.activeProducts() >= 2);
        assertTrue(summary.salesToday() >= 1);
        assertTrue(summary.salesTodayTotal().compareTo(new BigDecimal("262.000")) >= 0);
        assertTrue(summary.stockValue().compareTo(new BigDecimal("432.000")) >= 0);
        assertFalse(summary.recentMovements().isEmpty());
        assertTrue(summary.recentMovements().size() <= DashboardFacade.RECENT_MOVEMENTS);
        assertNotNull(summary.unreadAlerts());
    }

    @Test
    void anActivityLogLineIsStoredForTheSignedInUserAndCannotBeEditedThroughTheApplication() throws Exception {
        activityLog.record(session.currentUser().orElseThrow(), "TEST_ACTION", "Hand-written entry " + suffix);
        List<ActivityLogEntry> found = activityLog.entries(new ActivityLogFilter(null, null, username, suffix));
        assertEquals(1, found.size());
        assertEquals("TEST_ACTION", found.get(0).actionType());
        assertTrue(Set.of(ActivityLogRepository.class.getMethods()).stream().map(m -> m.getName())
                .collect(Collectors.toSet()).equals(Set.of("insert", "entries")), "append-only: no update or delete");
    }

    @Test
    void permissionsAreEnforcedByTheSprint3Services() {
        session.signIn(new AuthenticatedUser(userId, username, "Sales", "Only", Set.of("SALES_EMPLOYEE"),
                Set.of("DASHBOARD_VIEW", "SALE_VIEW")));
        assertThrows(AccessDeniedException.class, () -> reports.generate(ReportType.SALES, LocalDate.now(), LocalDate.now()));
        assertThrows(AccessDeniedException.class, () -> activityLog.entries(null));
        DashboardSummary summary = dashboard.summary();
        assertNull(summary.stockValue(), "stock valuation needs REPORT_VIEW");
        assertNull(summary.activeProducts());
        assertNotNull(summary.salesToday());
    }

    private static Set<String> allPermissions() {
        return Set.of("CATEGORY_CREATE", "PRODUCT_CREATE", "PRODUCT_DEACTIVATE", "PRODUCT_VIEW", "SUPPLIER_CREATE",
                "WAREHOUSE_CREATE", "WAREHOUSE_DEACTIVATE", "INVENTORY_VIEW", "MOVEMENT_VIEW", "STOCK_THRESHOLD_EDIT",
                "PURCHASE_ORDER_VIEW", "PURCHASE_ORDER_CREATE", "PURCHASE_ORDER_APPROVE", "PURCHASE_ORDER_CANCEL",
                "GOODS_RECEIPT_VIEW", "GOODS_RECEIPT_CREATE", "SUPPLIER_INVOICE_CREATE", "SALE_VIEW", "SALE_CREATE",
                "SALE_COMPLETE", "INVOICE_VIEW", "RETURN_VIEW", "CUSTOMER_RETURN_CREATE", "SUPPLIER_RETURN_MANAGE",
                "DASHBOARD_VIEW", "REPORT_VIEW", "ACTIVITY_LOG_VIEW");
    }
}
