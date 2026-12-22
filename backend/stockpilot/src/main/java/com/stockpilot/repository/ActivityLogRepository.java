package com.stockpilot.repository;

import com.stockpilot.model.ActivityLogEntry;
import com.stockpilot.service.ActivityLogFilter;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Append-only storage of the activity log: there is deliberately no update or delete operation. */
public interface ActivityLogRepository {
    void insert(Connection connection, long userId, String actionType, String description) throws SQLException;

    /** Newest first. */
    List<ActivityLogEntry> entries(Connection connection, ActivityLogFilter filter, int limit) throws SQLException;
}
