package com.stockpilot.repository;

import com.stockpilot.model.Notification;
import com.stockpilot.notification.NotificationMessage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static com.stockpilot.repository.JdbcSupport.*;

public class JdbcNotificationRepository implements NotificationRepository {

    @Override
    public void write(Connection c, NotificationMessage m) throws SQLException {
        insert(c, """
                INSERT INTO notifications (notification_type, title, message, required_permission, product_id,
                    warehouse_id, reference_code) VALUES (?, ?, ?, ?, ?, ?, ?)""",
                m.type(), m.title(), m.message(), m.requiredPermission(), m.productId(), m.warehouseId(),
                m.referenceCode());
    }

    @Override
    public List<Notification> visibleTo(Connection c, long userId, Set<String> permissionCodes, int limit)
            throws SQLException {
        if (permissionCodes.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", Collections.nCopies(permissionCodes.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.add(userId);
        params.addAll(permissionCodes);
        params.add(limit);
        try (PreparedStatement s = c.prepareStatement("""
                SELECT n.id, n.notification_type, n.title, n.message, n.reference_code, n.created_at,
                       r.user_id IS NOT NULL is_read
                FROM notifications n
                LEFT JOIN notification_reads r ON r.notification_id=n.id AND r.user_id=?
                WHERE n.required_permission IN (""" + placeholders + """
                )
                ORDER BY n.created_at DESC, n.id DESC LIMIT ?""")) {
            bind(s, params);
            try (ResultSet r = s.executeQuery()) {
                List<Notification> notifications = new ArrayList<>();
                while (r.next()) {
                    notifications.add(new Notification(r.getLong("id"), r.getString("notification_type"),
                            r.getString("title"), r.getString("message"), r.getString("reference_code"),
                            dateTime(r, "created_at"), r.getBoolean("is_read")));
                }
                return notifications;
            }
        }
    }

    @Override
    public void markAllRead(Connection c, long userId, Set<String> permissionCodes) throws SQLException {
        if (permissionCodes.isEmpty()) {
            return;
        }
        String placeholders = String.join(",", Collections.nCopies(permissionCodes.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.add(userId);
        params.addAll(permissionCodes);
        try (PreparedStatement s = c.prepareStatement(
                "INSERT IGNORE INTO notification_reads (notification_id, user_id) "
                        + "SELECT n.id, ? FROM notifications n WHERE n.required_permission IN (" + placeholders + ")")) {
            bind(s, params);
            s.executeUpdate();
        }
    }
}
