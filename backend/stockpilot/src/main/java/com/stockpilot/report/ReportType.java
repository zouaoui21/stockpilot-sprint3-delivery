package com.stockpilot.report;

/** The reports a manager can run (F25). Whether a report depends on a period is part of its definition. */
public enum ReportType {
    SALES("Sales by product", true),
    PURCHASES("Purchases by supplier", true),
    GROSS_PROFIT("Gross profit", true),
    STOCK_VALUATION("Estimated stock value", false);

    private final String label;
    private final boolean periodBased;

    ReportType(String label, boolean periodBased) {
        this.label = label;
        this.periodBased = periodBased;
    }

    public String label() {
        return label;
    }

    /** False for a snapshot of the current state, such as the stock valuation. */
    public boolean usesPeriod() {
        return periodBased;
    }

    @Override
    public String toString() {
        return label;
    }
}
