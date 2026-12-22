package com.stockpilot.dashboard;

import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.StockMovement;
import com.stockpilot.repository.DashboardRepository;
import com.stockpilot.repository.DashboardRepository.SalesFigures;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.MovementFilter;
import com.stockpilot.service.NotificationService;
import com.stockpilot.service.ServiceSupport;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Facade: the dashboard needs data from the inventory engine, the notification centre and a few counts of its own.
 * The screen asks this one class for a {@link DashboardSummary} and knows nothing about those collaborators.
 * Each figure is only gathered when the signed-in user holds the permission that governs it, so a sales employee
 * never triggers (or sees) stock valuation.
 */
public class DashboardFacade extends ServiceSupport {
    public static final int RECENT_MOVEMENTS = 8;

    private final InventoryService inventory;
    private final NotificationService notifications;
    private final DashboardRepository repository;
    private final Clock clock;

    public DashboardFacade(InventoryService inventory, NotificationService notifications,
                           DashboardRepository repository, ConnectionProvider connections,
                           TransactionManager transactions, SessionContext session, Clock clock) {
        super(connections, transactions, session);
        this.inventory = inventory;
        this.notifications = notifications;
        this.repository = repository;
        this.clock = clock;
    }

    public DashboardSummary summary() {
        authorize("DASHBOARD_VIEW");
        boolean products = session.hasPermission("PRODUCT_VIEW");
        boolean orders = session.hasPermission("PURCHASE_ORDER_VIEW");
        boolean sales = session.hasPermission("SALE_VIEW");
        boolean value = session.hasPermission("REPORT_VIEW");
        LocalDate today = LocalDate.now(clock);

        Figures figures = read(c -> new Figures(
                products ? repository.activeProducts(c) : null,
                orders ? repository.openOrders(c) : null,
                sales ? repository.sales(c, today, today.plusDays(1)) : null,
                value ? repository.stockValue(c) : null));

        Integer lowStock = session.hasPermission("INVENTORY_VIEW")
                ? Integer.valueOf(inventory.stockLevels(null, null, true).size()) : null;
        List<StockMovement> recent = session.hasPermission("MOVEMENT_VIEW")
                ? inventory.movements(MovementFilter.none()).stream().limit(RECENT_MOVEMENTS).toList() : List.of();

        return new DashboardSummary(figures.activeProducts(), lowStock, notifications.unreadCount(),
                figures.openOrders(),
                figures.sales() == null ? null : figures.sales().count(),
                figures.sales() == null ? null : figures.sales().total(),
                figures.stockValue(), recent);
    }

    private record Figures(Long activeProducts, Long openOrders, SalesFigures sales, BigDecimal stockValue) {
    }
}
