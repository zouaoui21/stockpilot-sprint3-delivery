package com.stockpilot.dashboard;

import com.stockpilot.model.MovementType;
import com.stockpilot.model.StockLevel;
import com.stockpilot.model.StockMovement;
import com.stockpilot.repository.DashboardRepository;
import com.stockpilot.security.AccessDeniedException;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.MovementFilter;
import com.stockpilot.service.NotificationService;
import com.stockpilot.service.UnitTestSupport;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DashboardFacadeTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);

    private static final class FakeRepository implements DashboardRepository {
        final List<String> calls = new ArrayList<>();
        LocalDate salesFrom;
        LocalDate salesTo;

        @Override
        public long activeProducts(Connection connection) {
            calls.add("products");
            return 42;
        }

        @Override
        public long openOrders(Connection connection) {
            calls.add("orders");
            return 3;
        }

        @Override
        public SalesFigures sales(Connection connection, LocalDate from, LocalDate toExclusive) {
            calls.add("sales");
            salesFrom = from;
            salesTo = toExclusive;
            return new SalesFigures(5, new BigDecimal("123.500"));
        }

        @Override
        public BigDecimal stockValue(Connection connection) {
            calls.add("value");
            return new BigDecimal("9999.000");
        }
    }

    private static StockMovement movement(int number) {
        return new StockMovement(number, LocalDateTime.of(2026, 12, 22, 9, 0).minusMinutes(number), MovementType.SALE,
                1, "A1", "Widget", "MAIN", -1, 10, null, "S-" + number, null, "admin");
    }

    private static DashboardFacade facade(SessionContext session, FakeRepository repository, int movements) {
        InventoryService inventory = new InventoryService(null, null, null, null, null, session) {
            @Override
            public List<StockLevel> stockLevels(String search, Long warehouseId, boolean lowOnly) {
                assertTrue(lowOnly);
                return List.of(low(), low());
            }

            @Override
            public List<StockMovement> movements(MovementFilter filter) {
                List<StockMovement> all = new ArrayList<>();
                for (int i = 1; i <= movements; i++) {
                    all.add(movement(i));
                }
                return all;
            }
        };
        NotificationService notifications = new NotificationService(null, null, null, session) {
            @Override
            public long unreadCount() {
                return 4;
            }
        };
        return new DashboardFacade(inventory, notifications, repository, UnitTestSupport.connections(),
                UnitTestSupport.transactions(), session, CLOCK);
    }

    private static StockLevel low() {
        return new StockLevel(1, "A1", "Widget", 1, "MAIN", "Main", 1, 5, BigDecimal.ONE, 1, true);
    }

    @Test
    void aUserWithoutTheDashboardPermissionIsRefused() {
        DashboardFacade facade = facade(UnitTestSupport.sessionWith("PRODUCT_VIEW"), new FakeRepository(), 0);
        assertThrows(AccessDeniedException.class, facade::summary);
    }

    @Test
    void aManagerSeesEveryIndicator() {
        FakeRepository repository = new FakeRepository();
        DashboardFacade facade = facade(UnitTestSupport.sessionWith("DASHBOARD_VIEW", "PRODUCT_VIEW", "PURCHASE_ORDER_VIEW",
                "SALE_VIEW", "REPORT_VIEW", "INVENTORY_VIEW", "MOVEMENT_VIEW"), repository, 3);

        DashboardSummary summary = facade.summary();

        assertEquals(42L, summary.activeProducts());
        assertEquals(2, summary.lowStockPositions());
        assertEquals(4L, summary.unreadAlerts());
        assertEquals(3L, summary.openOrders());
        assertEquals(5, summary.salesToday());
        assertEquals(new BigDecimal("123.500"), summary.salesTodayTotal());
        assertEquals(new BigDecimal("9999.000"), summary.stockValue());
        assertEquals(3, summary.recentMovements().size());
    }

    @Test
    void figuresAreHiddenAndNeverQueriedWithoutTheirPermission() {
        FakeRepository repository = new FakeRepository();
        DashboardFacade facade = facade(UnitTestSupport.sessionWith("DASHBOARD_VIEW", "SALE_VIEW"), repository, 3);

        DashboardSummary summary = facade.summary();

        assertNull(summary.activeProducts());
        assertNull(summary.openOrders());
        assertNull(summary.stockValue());
        assertNull(summary.lowStockPositions());
        assertEquals(5, summary.salesToday());
        assertEquals(4L, summary.unreadAlerts(), "alerts are always shown to a signed-in user");
        assertTrue(summary.recentMovements().isEmpty());
        assertEquals(List.of("sales"), repository.calls);
    }

    @Test
    void todayComesFromTheInjectedClock() {
        FakeRepository repository = new FakeRepository();
        facade(UnitTestSupport.sessionWith("DASHBOARD_VIEW", "SALE_VIEW"), repository, 0).summary();
        assertEquals(LocalDate.of(2026, 12, 22), repository.salesFrom);
        assertEquals(LocalDate.of(2026, 12, 23), repository.salesTo);
    }

    @Test
    void onlyTheMostRecentMovementsAreShown() {
        DashboardFacade facade = facade(UnitTestSupport.sessionWith("DASHBOARD_VIEW", "MOVEMENT_VIEW"),
                new FakeRepository(), 30);
        List<StockMovement> recent = facade.summary().recentMovements();
        assertEquals(DashboardFacade.RECENT_MOVEMENTS, recent.size());
        assertEquals(1, recent.get(0).id(), "the first movement returned is the newest");
    }
}
