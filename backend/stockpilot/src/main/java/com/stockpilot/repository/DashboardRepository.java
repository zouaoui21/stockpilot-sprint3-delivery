package com.stockpilot.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;

/** The few counts and totals the dashboard needs that no existing service provides. */
public interface DashboardRepository {
    record SalesFigures(int count, BigDecimal total) {
    }

    long activeProducts(Connection connection) throws SQLException;

    /** Orders that are submitted, approved or partially received. */
    long openOrders(Connection connection) throws SQLException;

    /** Sales made from {@code from} (inclusive) up to {@code toExclusive}. */
    SalesFigures sales(Connection connection, LocalDate from, LocalDate toExclusive) throws SQLException;

    BigDecimal stockValue(Connection connection) throws SQLException;
}
