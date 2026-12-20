package com.stockpilot.inventory;

import com.stockpilot.model.MovementType;
import com.stockpilot.notification.NotificationFactory;
import com.stockpilot.notification.NotificationMessage;
import com.stockpilot.model.PurchaseOrderStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LowStockObserverTest {
    private final List<NotificationMessage> written = new ArrayList<>();
    private final StockEventPublisher publisher = new StockEventPublisher();

    LowStockObserverTest() {
        publisher.subscribe(new LowStockObserver(new NotificationFactory(), (connection, message) -> written.add(message)));
    }

    private static StockEvent event(int before, int after, int previousMinimum, int minimum) {
        return new StockEvent(1, "SKU-1", "Widget", 2, "MAIN", MovementType.SALE, "SO-000001",
                before, after, previousMinimum, minimum);
    }

    @Test
    void alertsOnceWhenStockCrossesTheThreshold() throws Exception {
        publisher.publish(null, event(12, 9, 10, 10));
        assertEquals(1, written.size());
        assertEquals("LOW_STOCK", written.getFirst().type());
        assertEquals("INVENTORY_VIEW", written.getFirst().requiredPermission());
        assertTrue(written.getFirst().title().startsWith("Low stock"));

        publisher.publish(null, event(9, 7, 10, 10));
        assertEquals(1, written.size(), "Already low: no duplicate alert");
    }

    @Test
    void reachingZeroIsReportedAsOutOfStock() throws Exception {
        publisher.publish(null, event(3, 0, 0, 0));
        assertTrue(written.getFirst().title().startsWith("Out of stock"));
    }

    @Test
    void raisingTheThresholdAboveTheQuantityAlerts() throws Exception {
        publisher.publish(null, new StockEvent(1, "SKU-1", "Widget", 2, "MAIN", null, null, 8, 8, 5, 10));
        assertEquals(1, written.size());
    }

    @Test
    void receiptsThatLeaveTheLowZoneDoNotAlert() throws Exception {
        publisher.publish(null, event(2, 30, 10, 10));
        assertTrue(written.isEmpty());
    }

    @Test
    void orderNotificationsTargetApproversOnlyWhenSubmitted() {
        NotificationFactory factory = new NotificationFactory();
        assertEquals("PURCHASE_ORDER_APPROVE",
                factory.orderStatusChanged("PO-000001", "Acme", PurchaseOrderStatus.SUBMITTED).requiredPermission());
        assertEquals("PURCHASE_ORDER_VIEW",
                factory.orderStatusChanged("PO-000001", "Acme", PurchaseOrderStatus.APPROVED).requiredPermission());
    }
}
