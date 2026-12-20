package com.stockpilot.notification;

import com.stockpilot.inventory.StockEvent;
import com.stockpilot.model.PurchaseOrderStatus;

/**
 * Factory Method: the only place that decides which notification type, wording and audience
 * correspond to a business event, so services never build notification text themselves.
 */
public class NotificationFactory {

    public NotificationMessage lowStock(StockEvent event) {
        boolean outOfStock = event.newQuantity() == 0;
        String title = (outOfStock ? "Out of stock: " : "Low stock: ") + event.sku();
        String message = event.productName() + " in " + event.warehouseCode() + " is at " + event.newQuantity()
                + " unit(s); minimum threshold " + event.minimum() + ".";
        return new LowStockNotification(title, message, event.productId(), event.warehouseId(),
                event.referenceCode());
    }

    public NotificationMessage orderStatusChanged(String orderNumber, String supplierName,
                                                  PurchaseOrderStatus status) {
        String audience = status == PurchaseOrderStatus.SUBMITTED ? "PURCHASE_ORDER_APPROVE" : "PURCHASE_ORDER_VIEW";
        String message = switch (status) {
            case SUBMITTED -> "Purchase order " + orderNumber + " for " + supplierName + " is waiting for approval.";
            case APPROVED -> "Purchase order " + orderNumber + " for " + supplierName + " was approved and can be received.";
            case PARTIALLY_RECEIVED -> "Purchase order " + orderNumber + " was partially received.";
            case RECEIVED -> "Purchase order " + orderNumber + " is fully received.";
            case CANCELLED -> "Purchase order " + orderNumber + " for " + supplierName + " was cancelled.";
            case DRAFT -> "Purchase order " + orderNumber + " was returned to draft.";
        };
        return new OrderStatusNotification("Order " + orderNumber + ": " + status.label(), message, audience,
                orderNumber);
    }
}
