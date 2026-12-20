package com.stockpilot.notification;

/** A notification ready to be stored. Only users holding {@link #requiredPermission()} will see it. */
public sealed interface NotificationMessage permits LowStockNotification, OrderStatusNotification {
    String type();

    String title();

    String message();

    String requiredPermission();

    Long productId();

    Long warehouseId();

    String referenceCode();
}
