package com.stockpilot.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import static com.stockpilot.repository.JdbcSupport.*;

public class JdbcDashboardRepository implements DashboardRepository {

    @Override
    public long activeProducts(Connection c) throws SQLException {
        return count(c, "SELECT COUNT(*) FROM products WHERE active = TRUE");
    }

    @Override
    public long openOrders(Connection c) throws SQLException {
        return count(c, "SELECT COUNT(*) FROM purchase_orders "
                + "WHERE status IN ('SUBMITTED', 'APPROVED', 'PARTIALLY_RECEIVED')");
    }

    @Override
    public SalesFigures sales(Connection c, LocalDate from, LocalDate toExclusive) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(
                "SELECT COUNT(*) AS n, COALESCE(SUM(total_amount), 0) AS total FROM sales "
                        + "WHERE sold_at >= ? AND sold_at < ?")) {
            bind(s, List.of(from, toExclusive));
            try (ResultSet r = s.executeQuery()) {
                r.next();
                return new SalesFigures(r.getInt("n"), money(r, "total"));
            }
        }
    }

    @Override
    public BigDecimal stockValue(Connection c) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(
                "SELECT COALESCE(SUM(quantity * average_cost), 0) AS total FROM stock_levels");
             ResultSet r = s.executeQuery()) {
            r.next();
            return money(r, "total");
        }
    }

    private static long count(Connection c, String sql) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(sql); ResultSet r = s.executeQuery()) {
            r.next();
            return r.getLong(1);
        }
    }
}
