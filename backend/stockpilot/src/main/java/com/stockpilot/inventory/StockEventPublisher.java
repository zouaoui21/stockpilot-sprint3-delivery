package com.stockpilot.inventory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Subject of the Observer pattern: the inventory engine publishes here without knowing who listens. */
public class StockEventPublisher {
    private final List<StockObserver> observers = new CopyOnWriteArrayList<>();

    public void subscribe(StockObserver observer) {
        observers.add(observer);
    }

    public void unsubscribe(StockObserver observer) {
        observers.remove(observer);
    }

    public void publish(Connection connection, StockEvent event) throws SQLException {
        for (StockObserver observer : observers) {
            observer.onStockChanged(connection, event);
        }
    }
}
