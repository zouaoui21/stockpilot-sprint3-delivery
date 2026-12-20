package com.stockpilot.repository;

import com.stockpilot.model.Notification;
import com.stockpilot.notification.NotificationWriter;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;

public interface NotificationRepository extends NotificationWriter {
    List<Notification> visibleTo(Connection connection, long userId, Set<String> permissionCodes, int limit)
            throws SQLException;

    void markAllRead(Connection connection, long userId, Set<String> permissionCodes) throws SQLException;
}
