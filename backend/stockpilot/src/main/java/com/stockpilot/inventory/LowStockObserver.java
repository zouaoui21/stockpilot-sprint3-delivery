package com.stockpilot.inventory;

import com.stockpilot.notification.NotificationFactory;
import com.stockpilot.notification.NotificationWriter;

import java.sql.Connection;
import java.sql.SQLException;

/** Creates a low-stock notification when a stock position falls to or below its minimum threshold. */
public class LowStockObserver implements StockObserver {
    private final NotificationFactory factory;
    private final NotificationWriter writer;

    public LowStockObserver(NotificationFactory factory, NotificationWriter writer) {
        this.factory = factory;
        this.writer = writer;
    }

    @Override
    public void onStockChanged(Connection connection, StockEvent event) throws SQLException {
        if (event.enteredLowStock()) {
            writer.write(connection, factory.lowStock(event));
        }
    }
}
