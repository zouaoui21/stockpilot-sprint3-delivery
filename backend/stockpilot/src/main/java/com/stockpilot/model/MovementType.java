package com.stockpilot.model;

/** Every reason a stock quantity can change. Stored as text in stock_movements.movement_type. */
public enum MovementType {
    PURCHASE_RECEIPT("Purchase receipt"),
    SALE("Sale"),
    TRANSFER_OUT("Transfer out"),
    TRANSFER_IN("Transfer in"),
    CUSTOMER_RETURN("Customer return"),
    SUPPLIER_RETURN("Supplier return"),
    ADJUSTMENT("Stocktake adjustment");

    private final String label;

    MovementType(String label) {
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
