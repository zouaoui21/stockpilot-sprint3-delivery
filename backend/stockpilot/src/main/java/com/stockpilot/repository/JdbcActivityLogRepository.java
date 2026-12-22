package com.stockpilot.repository;

import com.stockpilot.model.ActivityLogEntry;
import com.stockpilot.service.ActivityLogFilter;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static com.stockpilot.repository.JdbcSupport.*;

public class JdbcActivityLogRepository implements ActivityLogRepository {

    @Override
    public void insert(Connection c, long userId, String actionType, String description) throws SQLException {
        JdbcSupport.insert(c, "INSERT INTO activity_log (user_id, action_type, description) VALUES (?, ?, ?)",
                userId, actionType, description);
    }

    @Override
    public List<ActivityLogEntry> entries(Connection c, ActivityLogFilter filter, int limit) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT a.id, a.created_at, u.username, a.action_type, a.description
                FROM activity_log a
                JOIN users u ON u.id = a.user_id
                WHERE 1 = 1""");
        List<Object> values = new ArrayList<>();
        if (filter.from() != null) {
            sql.append(" AND a.created_at >= ?");
            values.add(filter.from());
        }
        if (filter.to() != null) {
            sql.append(" AND a.created_at < ?");
            values.add(filter.to().plusDays(1));
        }
        if (filter.userSearch() != null && !filter.userSearch().isBlank()) {
            sql.append(" AND u.username LIKE ?");
            values.add(like(filter.userSearch()));
        }
        if (filter.textSearch() != null && !filter.textSearch().isBlank()) {
            sql.append(" AND (a.action_type LIKE ? OR a.description LIKE ?)");
            values.add(like(filter.textSearch()));
            values.add(like(filter.textSearch()));
        }
        sql.append(" ORDER BY a.created_at DESC, a.id DESC LIMIT ").append(Math.max(1, limit));
        try (PreparedStatement s = c.prepareStatement(sql.toString())) {
            bind(s, values);
            try (ResultSet r = s.executeQuery()) {
                List<ActivityLogEntry> entries = new ArrayList<>();
                while (r.next()) {
                    entries.add(new ActivityLogEntry(r.getLong("id"), dateTime(r, "created_at"),
                            r.getString("username"), r.getString("action_type"), r.getString("description")));
                }
                return entries;
            }
        }
    }
}
