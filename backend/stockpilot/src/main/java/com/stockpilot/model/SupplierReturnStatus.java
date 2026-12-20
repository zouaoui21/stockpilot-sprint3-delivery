package com.stockpilot.model;

public enum SupplierReturnStatus {
    PENDING("Pending dispatch"),
    DISPATCHED("Dispatched"),
    CANCELLED("Cancelled");

    private final String label;

    SupplierReturnStatus(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
