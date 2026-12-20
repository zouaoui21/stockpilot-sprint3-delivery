package com.stockpilot.notification;

public record LowStockNotification(String title, String message, Long productId, Long warehouseId,
                                   String referenceCode) implements NotificationMessage {
    @Override
    public String type() {
        return "LOW_STOCK";
    }

    @Override
    public String requiredPermission() {
        return "INVENTORY_VIEW";
    }
}
