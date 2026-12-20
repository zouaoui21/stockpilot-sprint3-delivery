package com.stockpilot.purchasing.state;

import com.stockpilot.model.PurchaseOrderStatus;

/** Refuses every transition by default; each concrete state only overrides what it allows. */
abstract class AbstractPurchaseOrderState implements PurchaseOrderState {

    @Override
    public boolean isEditable() {
        return false;
    }

    @Override
    public boolean canReceive() {
        return false;
    }

    @Override
    public boolean canReturnToSupplier() {
        return false;
    }

    @Override
    public PurchaseOrderStatus submit() {
        throw refused("submitted");
    }

    @Override
    public PurchaseOrderStatus returnToDraft() {
        throw refused("returned to draft");
    }

    @Override
    public PurchaseOrderStatus approve() {
        throw refused("approved");
    }

    @Override
    public PurchaseOrderStatus cancel() {
        throw refused("cancelled");
    }

    @Override
    public PurchaseOrderStatus receive(boolean fullyReceived) {
        throw new IllegalTransitionException("Goods can only be received on approved or partially received orders. "
                + "This order is " + status().label().toLowerCase() + ".");
    }

    private IllegalTransitionException refused(String action) {
        return new IllegalTransitionException("A " + status().label().toLowerCase()
                + " purchase order cannot be " + action + ".");
    }
}
