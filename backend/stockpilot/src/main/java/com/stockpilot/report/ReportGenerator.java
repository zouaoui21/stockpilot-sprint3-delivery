package com.stockpilot.report;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Strategy: one interchangeable way to build a report. {@code ReportService} holds one generator per
 * {@link ReportType} and picks the one the user chose; adding a report means adding a class, not editing a switch.
 */
public interface ReportGenerator {
    ReportType type();

    /** @param period the chosen period, or {@code null} when {@link ReportType#usesPeriod()} is false */
    ReportTable generate(Connection connection, ReportPeriod period) throws SQLException;
}
