package com.stockpilot.database;

import com.stockpilot.command.CommandExecutor;
import com.stockpilot.command.CompleteSaleCommand;
import com.stockpilot.command.FinalizeStocktakeCommand;
import com.stockpilot.inventory.LowStockObserver;
import com.stockpilot.inventory.StockEventPublisher;
import com.stockpilot.inventory.WeightedAverageCostStrategy;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.PurchaseOrderLine;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.model.SaleLine;
import com.stockpilot.model.StockLevel;
import com.stockpilot.model.StockMovement;
import com.stockpilot.model.StocktakeLine;
import com.stockpilot.notification.NotificationFactory;
import com.stockpilot.repository.*;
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

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end Sprint 2 journey from the specification: order 50 units, two receipts, sale, return, transfer,
 * stocktake, supplier return — plus rollback and concurrency-sensitive rules.
 * Run with -Dstockpilot.db.integration=true against a disposable database.
 */
@EnabledIfSystemProperty(named = "stockpilot.db.integration", matches = "true")
class Sprint2OperationsIntegrationTest {
    private ConnectionProvider connections;
    private SessionContext session;
    private InventoryService inventory;
    private PurchaseOrderService purchasing;
    private SalesService sales;
    private TransferService transfers;
    private ReturnService returns;
    private StocktakeService stocktakes;
    private NotificationService notifications;
    private ReferenceDataService referenceData;

    private long userId;
    private long supplierId;
    private long mainWarehouse;
    private long secondWarehouse;
    private long productA;
    private long productB;
    private String suffix;

    @BeforeEach
    void setUp() throws Exception {
        connections = new DriverManagerConnectionProvider(DatabaseConfig.load());
        TransactionManager transactions = new TransactionManager(connections);
        new DatabaseInitializer(connections, transactions).initialize();
        suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection c = connections.getConnection();
             PreparedStatement s = c.prepareStatement(
                     "INSERT INTO users (username, password_hash, first_name, last_name, active, approved) VALUES (?, 'x', 'Test', 'Manager', TRUE, TRUE)",
                     java.sql.Statement.RETURN_GENERATED_KEYS)) {
            s.setString(1, "s2_" + suffix);
            s.executeUpdate();
            try (ResultSet keys = s.getGeneratedKeys()) {
                keys.next();
                userId = keys.getLong(1);
            }
        }
        session = new SessionContext();
        session.signIn(new AuthenticatedUser(userId, "s2_" + suffix, "Test", "Manager", Set.of("ADMIN"), allPermissions()));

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
        transfers = new TransferService(operations, inventory, executor, connections, transactions, session);
        returns = new ReturnService(operations, salesRepository, purchasingRepository, inventory, executor, connections,
                transactions, session);
        stocktakes = new StocktakeService(operations, lookups, inventory, executor, connections, transactions, session);
        notifications = new NotificationService(notificationRepository, connections, transactions, session);
        referenceData = new ReferenceDataService(new JdbcReferenceDataRepository(connections), connections,
                transactions, session);

        long category = referenceData.saveCategory(null, new CategoryInput(null, "S2 cat " + suffix, null));
        supplierId = referenceData.saveSupplier(null, new SupplierInput("S2 supplier " + suffix, null, null, null));
        mainWarehouse = referenceData.saveWarehouse(null, new WarehouseInput("M" + suffix, "Main " + suffix, null));
        secondWarehouse = referenceData.saveWarehouse(null, new WarehouseInput("S" + suffix, "Second " + suffix, null));
        productA = referenceData.saveProduct(null, new ProductInput("A" + suffix, null, "Widget " + suffix, null,
                category, new BigDecimal("20.000")));
        productB = referenceData.saveProduct(null, new ProductInput("B" + suffix, null, "Gadget " + suffix, null,
                category, new BigDecimal("5.500")));
    }

    @AfterEach
    void cleanUp() throws Exception {
        // The database is disposable: test rows are left for inspection but use unique codes, so reruns never clash.
        session.signOut();
    }

    @Test
    void fullPurchasingSalesAndStockJourneyKeepsQuantitiesCostsAndHistoryConsistent() {
        // ---- supplier order: draft → submitted → approved
        DocumentId order = purchasing.createDraft(new PurchaseOrderInput(supplierId, mainWarehouse,
                LocalDate.now().plusDays(7), "Integration order", List.of(
                new PurchaseOrderLineInput(productA, 50, new BigDecimal("10.00")),
                new PurchaseOrderLineInput(productB, 20, new BigDecimal("2.00")))));
        assertTrue(order.number().startsWith("PO-"));
        assertThrows(BusinessRuleException.class, () -> purchasing.receive(order.id(),
                List.of(new ReceiptLineInput(lineFor(order.id(), productA).id(), 1, null)), null),
                "A draft order cannot be received");
        purchasing.submit(order.id());
        purchasing.approve(order.id());
        assertEquals(PurchaseOrderStatus.APPROVED, status(order.id()));

        // ---- two partial receipts with different costs → weighted average cost
        PurchaseOrderLine lineA = lineFor(order.id(), productA);
        PurchaseOrderLine lineB = lineFor(order.id(), productB);
        purchasing.receive(order.id(), List.of(new ReceiptLineInput(lineA.id(), 30, null)), "First delivery");
        assertEquals(PurchaseOrderStatus.PARTIALLY_RECEIVED, status(order.id()));
        assertThrows(BusinessRuleException.class, () -> purchasing.receive(order.id(),
                List.of(new ReceiptLineInput(lineA.id(), 21, null)), null), "Cannot receive more than ordered");
        purchasing.receive(order.id(), List.of(new ReceiptLineInput(lineA.id(), 20, new BigDecimal("12.50")),
                new ReceiptLineInput(lineB.id(), 20, null)), "Second delivery");
        assertEquals(PurchaseOrderStatus.RECEIVED, status(order.id()));
        StockLevel a = level(productA, mainWarehouse);
        assertEquals(50, a.quantity());
        assertEquals(0, new BigDecimal("11.0000").compareTo(a.averageCost()), "(30×10 + 20×12.5) / 50 = 11");
        assertEquals(2, purchasing.receipts("", order.id()).size());

        // ---- supplier invoice linked to the order
        long invoiceId = purchasing.recordSupplierInvoice(new SupplierInvoiceInput(supplierId, order.id(),
                "SUP-" + suffix, LocalDate.now(), new BigDecimal("590.000")));
        assertTrue(invoiceId > 0);
        assertThrows(BusinessRuleException.class, () -> purchasing.recordSupplierInvoice(new SupplierInvoiceInput(
                supplierId, order.id(), "SUP-" + suffix, LocalDate.now(), BigDecimal.ONE)), "Duplicate reference");

        // ---- low-stock threshold, then a sale that crosses it
        inventory.setMinimumQuantity(productA, mainWarehouse, 40);
        CompleteSaleCommand.Result sale = sales.completeSale(new SaleInput(mainWarehouse, null, List.of(
                new ProductQuantity(productA, 12), new ProductQuantity(productB, 4))));
        assertTrue(sale.invoice().number().startsWith("INV-"));
        assertEquals(0, new BigDecimal("262.000").compareTo(sale.total()), "12×20 + 4×5.5");
        assertEquals(38, level(productA, mainWarehouse).quantity());
        assertTrue(notifications.notifications().stream()
                .anyMatch(n -> n.title().contains("A" + suffix) && n.type().equals("LOW_STOCK")));
        List<SaleLine> saleLines = sales.saleLines(sale.sale().id());
        SaleLine soldA = saleLines.stream().filter(l -> l.productId() == productA).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("11.0000").compareTo(soldA.unitCost()), "Cost at sale time is preserved");
        assertTrue(sales.invoiceDocument(sale.sale().id()).render().contains(sale.invoice().number()));

        // ---- customer return: 2 restocked, 1 damaged
        returns.createCustomerReturn(new CustomerReturnInput(sale.sale().id(), "Wrong size",
                List.of(new CustomerReturnLineInput(soldA.id(), 2, true))));
        returns.createCustomerReturn(new CustomerReturnInput(sale.sale().id(), "Damaged",
                List.of(new CustomerReturnLineInput(soldA.id(), 1, false))));
        assertEquals(40, level(productA, mainWarehouse).quantity());
        assertThrows(BusinessRuleException.class, () -> returns.createCustomerReturn(new CustomerReturnInput(
                sale.sale().id(), "Too many", List.of(new CustomerReturnLineInput(soldA.id(), 10, true)))),
                "Only 9 of 12 can still be returned");

        // ---- transfer keeps cost and moves quantities together
        DocumentId transfer = transfers.transfer(new TransferInput(mainWarehouse, secondWarehouse, "Rebalance",
                List.of(new ProductQuantity(productA, 15))));
        assertTrue(transfer.number().startsWith("TR-"));
        assertEquals(25, level(productA, mainWarehouse).quantity());
        StockLevel moved = level(productA, secondWarehouse);
        assertEquals(15, moved.quantity());
        assertEquals(0, new BigDecimal("11.0000").compareTo(moved.averageCost()));
        assertEquals(40, moved.productTotal());

        // ---- stocktake: count 23 instead of 25 → -2 adjustment
        DocumentId stocktake = stocktakes.start(mainWarehouse, "Year end");
        assertThrows(BusinessRuleException.class, () -> stocktakes.start(mainWarehouse, null), "One open count per warehouse");
        StocktakeLine countLine = stocktakes.lines(stocktake.id()).stream()
                .filter(l -> l.productId() == productA).findFirst().orElseThrow();
        assertEquals(25, countLine.expectedQuantity());
        stocktakes.saveCounts(stocktake.id(), List.of(new StocktakeCount(countLine.id(), 23)));
        FinalizeStocktakeCommand.Result result = stocktakes.finalizeStocktake(stocktake.id());
        assertEquals(1, result.adjustedLines());
        assertEquals(-2, result.netChange());
        assertEquals(23, level(productA, mainWarehouse).quantity());
        assertThrows(BusinessRuleException.class, () -> stocktakes.finalizeStocktake(stocktake.id()));

        // ---- supplier return: pending (no stock change) → dispatched (stock decreases)
        DocumentId supplierReturn = returns.createSupplierReturn(new SupplierReturnInput(order.id(), "Faulty batch",
                List.of(new SupplierReturnLineInput(lineB.id(), 3))));
        assertEquals(16, level(productB, mainWarehouse).quantity());
        returns.dispatchSupplierReturn(supplierReturn.id());
        assertEquals(13, level(productB, mainWarehouse).quantity());
        assertThrows(BusinessRuleException.class, () -> returns.dispatchSupplierReturn(supplierReturn.id()));

        // ---- history contains every operation type for product A, newest first
        List<StockMovement> history = inventory.movements(new MovementFilter(null, null, "A" + suffix, null, null, null));
        assertEquals(Set.of(MovementType.PURCHASE_RECEIPT, MovementType.SALE, MovementType.CUSTOMER_RETURN,
                        MovementType.TRANSFER_OUT, MovementType.TRANSFER_IN, MovementType.ADJUSTMENT),
                history.stream().map(StockMovement::type).collect(java.util.stream.Collectors.toSet()));
        assertEquals(23, history.stream().filter(m -> m.warehouseCode().equals("M" + suffix))
                .findFirst().orElseThrow().quantityAfter(), "Latest movement shows the resulting quantity");
    }

    @Test
    void saleWithOneLineShortOfStockRollsBackTheWholeSale() throws Exception {
        receiveDirect(productA, 5);
        receiveDirect(productB, 10);
        long salesBefore = count("SELECT COUNT(*) FROM sales WHERE warehouse_id=" + mainWarehouse);
        BusinessRuleException error = assertThrows(BusinessRuleException.class, () -> sales.completeSale(new SaleInput(
                mainWarehouse, null, List.of(new ProductQuantity(productB, 3), new ProductQuantity(productA, 6)))));
        assertTrue(error.getMessage().contains("Not enough stock"));
        assertEquals(10, level(productB, mainWarehouse).quantity(), "First line was not committed");
        assertEquals(salesBefore, count("SELECT COUNT(*) FROM sales WHERE warehouse_id=" + mainWarehouse));
        assertEquals(0, count("SELECT COUNT(*) FROM stock_movements WHERE movement_type='SALE' AND warehouse_id=" + mainWarehouse));
    }

    @Test
    void inactiveWarehouseRejectsNewOperationsAndPermissionsAreEnforcedInServices() throws Exception {
        receiveDirect(productA, 5);
        referenceData.setActive("warehouse", secondWarehouse, false);
        assertThrows(BusinessRuleException.class, () -> transfers.transfer(new TransferInput(mainWarehouse,
                secondWarehouse, null, List.of(new ProductQuantity(productA, 1)))));
        assertEquals(5, level(productA, mainWarehouse).quantity());

        session.signIn(new AuthenticatedUser(userId, "seller", "Sales", "Only", Set.of("SALES_EMPLOYEE"),
                Set.of("SALE_VIEW", "SALE_CREATE", "SALE_COMPLETE", "INVENTORY_VIEW")));
        assertThrows(AccessDeniedException.class, () -> purchasing.approve(1L));
        assertThrows(AccessDeniedException.class, () -> stocktakes.finalizeStocktake(1L));
        assertThrows(AccessDeniedException.class, () -> transfers.transfer(new TransferInput(mainWarehouse,
                secondWarehouse, null, List.of(new ProductQuantity(productA, 1)))));
    }

    @Test
    void orderValidationReportsEveryProblemAndCancelledOrdersCannotBeApproved() {
        referenceData.setActive("product", productB, false);
        BusinessRuleException error = assertThrows(BusinessRuleException.class, () -> purchasing.createDraft(
                new PurchaseOrderInput(supplierId, mainWarehouse, LocalDate.now().minusDays(1), null, List.of(
                        new PurchaseOrderLineInput(productA, 0, new BigDecimal("1")),
                        new PurchaseOrderLineInput(productB, 1, new BigDecimal("1"))))));
        assertTrue(error.getMessage().contains("expected delivery date"));
        assertTrue(error.getMessage().contains("Line 1"));
        assertTrue(error.getMessage().contains("Line 2: the product is inactive"));

        DocumentId order = purchasing.createDraft(new PurchaseOrderInput(supplierId, mainWarehouse, null, null,
                List.of(new PurchaseOrderLineInput(productA, 5, new BigDecimal("3")))));
        purchasing.cancel(order.id(), "No longer needed");
        assertThrows(BusinessRuleException.class, () -> purchasing.approve(order.id()));
        assertThrows(BusinessRuleException.class, () -> purchasing.updateDraft(order.id(),
                new PurchaseOrderInput(supplierId, mainWarehouse, null, null,
                        List.of(new PurchaseOrderLineInput(productA, 6, new BigDecimal("3"))))));
    }

    // ---------------------------------------------------------------- helpers

    private void receiveDirect(long productId, int quantity) {
        DocumentId order = purchasing.createDraft(new PurchaseOrderInput(supplierId, mainWarehouse, null, null,
                List.of(new PurchaseOrderLineInput(productId, quantity, new BigDecimal("1.00")))));
        purchasing.submit(order.id());
        purchasing.approve(order.id());
        purchasing.receive(order.id(), List.of(new ReceiptLineInput(lineFor(order.id(), productId).id(), quantity, null)), null);
    }

    private PurchaseOrderLine lineFor(long orderId, long productId) {
        return purchasing.lines(orderId).stream().filter(l -> l.productId() == productId).findFirst().orElseThrow();
    }

    private PurchaseOrderStatus status(long orderId) {
        return purchasing.orders("", null).stream().filter(o -> o.id() == orderId).findFirst().orElseThrow().status();
    }

    private StockLevel level(long productId, long warehouseId) {
        return inventory.stockLevels("", warehouseId, false).stream().filter(l -> l.productId() == productId)
                .findFirst().orElseThrow();
    }

    private long count(String sql) throws Exception {
        try (Connection c = connections.getConnection(); var s = c.createStatement(); var r = s.executeQuery(sql)) {
            r.next();
            return r.getLong(1);
        }
    }

    private static Set<String> allPermissions() {
        return Set.of("CATEGORY_CREATE", "PRODUCT_CREATE", "PRODUCT_DEACTIVATE", "SUPPLIER_CREATE", "WAREHOUSE_CREATE",
                "WAREHOUSE_DEACTIVATE", "INVENTORY_VIEW", "MOVEMENT_VIEW", "STOCK_THRESHOLD_EDIT",
                "PURCHASE_ORDER_VIEW", "PURCHASE_ORDER_CREATE", "PURCHASE_ORDER_APPROVE", "PURCHASE_ORDER_CANCEL",
                "GOODS_RECEIPT_VIEW", "GOODS_RECEIPT_CREATE", "SUPPLIER_INVOICE_CREATE", "SALE_VIEW", "SALE_CREATE",
                "SALE_COMPLETE", "INVOICE_VIEW", "TRANSFER_VIEW", "TRANSFER_CREATE", "RETURN_VIEW",
                "CUSTOMER_RETURN_CREATE", "SUPPLIER_RETURN_MANAGE", "STOCKTAKE_VIEW", "STOCKTAKE_CREATE", "STOCK_ADJUST");
    }
}
