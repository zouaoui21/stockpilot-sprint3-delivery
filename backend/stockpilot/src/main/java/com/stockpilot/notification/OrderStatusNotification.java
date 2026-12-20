package com.stockpilot.notification;

public record OrderStatusNotification(String title, String message, String requiredPermission,
                                      String referenceCode) implements NotificationMessage {
    @Override
    public String type() {
        return "ORDER_STATUS";
    }

    @Override
    public Long productId() {
        return null;
    }

    @Override
    public Long warehouseId() {
        return null;
    }
}
