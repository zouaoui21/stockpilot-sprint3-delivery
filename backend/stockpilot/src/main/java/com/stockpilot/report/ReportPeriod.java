package com.stockpilot.report;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** An inclusive range of days a report covers. Invalid ranges are rejected with a message a user can act on. */
public record ReportPeriod(LocalDate from, LocalDate to) {
    public static final int MAX_DAYS = 366 * 5;

    public ReportPeriod {
        if (from == null || to == null) {
            throw new IllegalArgumentException("Choose both the first and the last day of the period.");
        }
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("The end date cannot be before the start date.");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new IllegalArgumentException("A report can cover at most five years.");
        }
    }

    /** First instant of the period (midnight of the first day). */
    public LocalDate startInclusive() {
        return from;
    }

    /** First day after the period, used as an exclusive upper bound so the last day is fully included. */
    public LocalDate endExclusive() {
        return to.plusDays(1);
    }
}
