package com.stockpilot.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Small JDBC helpers shared by the Sprint 2 repositories. */
final class JdbcSupport {
    private JdbcSupport() {
    }

    static String like(String search) {
        String text = search == null ? "" : search.trim();
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    static void bind(PreparedStatement statement, List<?> values) throws SQLException {
        for (int index = 0; index < values.size(); index++) {
            Object value = values.get(index);
            if (value instanceof LocalDate date) {
                statement.setDate(index + 1, Date.valueOf(date));
            } else if (value instanceof LocalDateTime dateTime) {
                statement.setTimestamp(index + 1, Timestamp.valueOf(dateTime));
            } else {
                statement.setObject(index + 1, value);
            }
        }
    }

    static long insert(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(statement, java.util.Arrays.asList(values));
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Insert returned no identifier.");
                }
                return keys.getLong(1);
            }
        }
    }

    static int update(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, java.util.Arrays.asList(values));
            return statement.executeUpdate();
        }
    }

    /**
     * Gives a document its readable number, e.g. PO-000042, derived from its identifier so it is unique
     * without a separate sequence table. Table and column names are constants supplied by repositories.
     */
    static String assignNumber(Connection connection, String table, String column, long id, String prefix)
            throws SQLException {
        String number = String.format("%s-%06d", prefix, id);
        update(connection, "UPDATE " + table + " SET " + column + "=? WHERE id=?", number, id);
        return number;
    }

    static LocalDateTime dateTime(ResultSet results, String column) throws SQLException {
        Timestamp value = results.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime();
    }

    static LocalDate date(ResultSet results, String column) throws SQLException {
        Date value = results.getDate(column);
        return value == null ? null : value.toLocalDate();
    }

    static Long nullableLong(ResultSet results, String column) throws SQLException {
        long value = results.getLong(column);
        return results.wasNull() ? null : value;
    }

    static Integer nullableInt(ResultSet results, String column) throws SQLException {
        int value = results.getInt(column);
        return results.wasNull() ? null : value;
    }

    static BigDecimal money(ResultSet results, String column) throws SQLException {
        BigDecimal value = results.getBigDecimal(column);
        return value == null ? BigDecimal.ZERO : value;
    }
}
