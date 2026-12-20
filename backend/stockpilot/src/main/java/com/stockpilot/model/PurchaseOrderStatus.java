package com.stockpilot.model;

/** Status values shared by the database, the services and the interface. */
public enum PurchaseOrderStatus {
    DRAFT("Draft"),
    SUBMITTED("Submitted"),
    APPROVED("Approved"),
    PARTIALLY_RECEIVED("Partially received"),
    RECEIVED("Received"),
    CANCELLED("Cancelled");

    private final String label;

    PurchaseOrderStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    @Override
    public String toString() {
        return label;
    }
}
