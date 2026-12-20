package com.stockpilot.inventory;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Observer pattern: reacts to stock changes. Observers receive the transaction's connection, so anything they
 * write (for example a notification) is rolled back together with the operation if it fails.
 */
@FunctionalInterface
public interface StockObserver {
    void onStockChanged(Connection connection, StockEvent event) throws SQLException;
}
