package com.stockpilot.model;

public enum StocktakeStatus {
    IN_PROGRESS("In progress"),
    FINALIZED("Finalized"),
    CANCELLED("Cancelled");

    private final String label;

    StocktakeStatus(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
