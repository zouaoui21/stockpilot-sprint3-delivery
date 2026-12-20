package com.stockpilot.purchasing.state;

import com.stockpilot.model.PurchaseOrderStatus;

/**
 * State pattern: each status object answers which transitions are allowed and returns the next status.
 * Services ask the state instead of repeating status checks, so the lifecycle lives in one place:
 * <pre>
 * DRAFT → SUBMITTED → APPROVED → PARTIALLY_RECEIVED → RECEIVED
 *   ↓         ↓           ↓
 * CANCELLED  CANCELLED  CANCELLED      (SUBMITTED can also be sent back to DRAFT)
 * </pre>
 */
public interface PurchaseOrderState {
    PurchaseOrderStatus status();

    boolean isEditable();

    boolean canReceive();

    boolean canReturnToSupplier();

    PurchaseOrderStatus submit();

    PurchaseOrderStatus returnToDraft();

    PurchaseOrderStatus approve();

    PurchaseOrderStatus cancel();

    /** @param fullyReceived true when, after this receipt, every line has received its ordered quantity */
    PurchaseOrderStatus receive(boolean fullyReceived);

    default void ensureEditable() {
        if (!isEditable()) {
            throw new IllegalTransitionException("Only draft purchase orders can be edited. This order is "
                    + status().label().toLowerCase() + ".");
        }
    }
}
