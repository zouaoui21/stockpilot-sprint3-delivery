package com.stockpilot.purchasing.state;

import com.stockpilot.model.PurchaseOrderStatus;

/** Maps a stored status to its state object. States are stateless, so one shared instance each is enough. */
public final class PurchaseOrderStates {
    private static final PurchaseOrderState DRAFT = new DraftState();
    private static final PurchaseOrderState SUBMITTED = new SubmittedState();
    private static final PurchaseOrderState APPROVED = new ApprovedState();
    private static final PurchaseOrderState PARTIALLY_RECEIVED = new PartiallyReceivedState();
    private static final PurchaseOrderState RECEIVED = new ReceivedState();
    private static final PurchaseOrderState CANCELLED = new CancelledState();

    private PurchaseOrderStates() {
    }

    public static PurchaseOrderState of(PurchaseOrderStatus status) {
        return switch (status) {
            case DRAFT -> DRAFT;
            case SUBMITTED -> SUBMITTED;
            case APPROVED -> APPROVED;
            case PARTIALLY_RECEIVED -> PARTIALLY_RECEIVED;
            case RECEIVED -> RECEIVED;
            case CANCELLED -> CANCELLED;
        };
    }

    static final class DraftState extends AbstractPurchaseOrderState {
        @Override public PurchaseOrderStatus status() { return PurchaseOrderStatus.DRAFT; }
        @Override public boolean isEditable() { return true; }
        @Override public PurchaseOrderStatus submit() { return PurchaseOrderStatus.SUBMITTED; }
        @Override public PurchaseOrderStatus cancel() { return PurchaseOrderStatus.CANCELLED; }
    }

    static final class SubmittedState extends AbstractPurchaseOrderState {
        @Override public PurchaseOrderStatus status() { return PurchaseOrderStatus.SUBMITTED; }
        @Override public PurchaseOrderStatus approve() { return PurchaseOrderStatus.APPROVED; }
        @Override public PurchaseOrderStatus returnToDraft() { return PurchaseOrderStatus.DRAFT; }
        @Override public PurchaseOrderStatus cancel() { return PurchaseOrderStatus.CANCELLED; }
    }

    static final class ApprovedState extends AbstractPurchaseOrderState {
        @Override public PurchaseOrderStatus status() { return PurchaseOrderStatus.APPROVED; }
        @Override public boolean canReceive() { return true; }
        @Override public PurchaseOrderStatus cancel() { return PurchaseOrderStatus.CANCELLED; }
        @Override public PurchaseOrderStatus receive(boolean fullyReceived) {
            return fullyReceived ? PurchaseOrderStatus.RECEIVED : PurchaseOrderStatus.PARTIALLY_RECEIVED;
        }
    }

    /** Goods already entered stock, so cancelling is refused: received history must stay consistent. */
    static final class PartiallyReceivedState extends AbstractPurchaseOrderState {
        @Override public PurchaseOrderStatus status() { return PurchaseOrderStatus.PARTIALLY_RECEIVED; }
        @Override public boolean canReceive() { return true; }
        @Override public boolean canReturnToSupplier() { return true; }
        @Override public PurchaseOrderStatus receive(boolean fullyReceived) {
            return fullyReceived ? PurchaseOrderStatus.RECEIVED : PurchaseOrderStatus.PARTIALLY_RECEIVED;
        }
    }

    static final class ReceivedState extends AbstractPurchaseOrderState {
        @Override public PurchaseOrderStatus status() { return PurchaseOrderStatus.RECEIVED; }
        @Override public boolean canReturnToSupplier() { return true; }
    }

    static final class CancelledState extends AbstractPurchaseOrderState {
        @Override public PurchaseOrderStatus status() { return PurchaseOrderStatus.CANCELLED; }
    }
}
