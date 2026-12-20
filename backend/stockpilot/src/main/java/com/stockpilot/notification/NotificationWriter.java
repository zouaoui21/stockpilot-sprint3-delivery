package com.stockpilot.notification;

import java.sql.Connection;
import java.sql.SQLException;

@FunctionalInterface
public interface NotificationWriter {
    void write(Connection connection, NotificationMessage message) throws SQLException;
}
