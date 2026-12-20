package com.stockpilot.purchasing.state;

import com.stockpilot.model.PurchaseOrderStatus;
import org.junit.jupiter.api.Test;

import static com.stockpilot.model.PurchaseOrderStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class PurchaseOrderStateTest {
    private static PurchaseOrderState state(PurchaseOrderStatus status) {
        return PurchaseOrderStates.of(status);
    }

    @Test
    void followsTheNominalLifecycle() {
        assertEquals(SUBMITTED, state(DRAFT).submit());
        assertEquals(APPROVED, state(SUBMITTED).approve());
        assertEquals(PARTIALLY_RECEIVED, state(APPROVED).receive(false));
        assertEquals(RECEIVED, state(PARTIALLY_RECEIVED).receive(true));
    }

    @Test
    void onlyDraftsAreEditable() {
        assertTrue(state(DRAFT).isEditable());
        for (PurchaseOrderStatus status : new PurchaseOrderStatus[]{SUBMITTED, APPROVED, PARTIALLY_RECEIVED, RECEIVED, CANCELLED}) {
            assertFalse(state(status).isEditable());
            assertThrows(IllegalTransitionException.class, () -> state(status).ensureEditable());
        }
    }

    @Test
    void aDraftOrderCannotBeReceived() {
        assertFalse(state(DRAFT).canReceive());
        assertThrows(IllegalTransitionException.class, () -> state(DRAFT).receive(false));
        assertThrows(IllegalTransitionException.class, () -> state(SUBMITTED).receive(true));
    }

    @Test
    void cancellationIsRefusedOnceGoodsWereReceived() {
        assertEquals(CANCELLED, state(DRAFT).cancel());
        assertEquals(CANCELLED, state(SUBMITTED).cancel());
        assertEquals(CANCELLED, state(APPROVED).cancel());
        assertThrows(IllegalTransitionException.class, () -> state(PARTIALLY_RECEIVED).cancel());
        assertThrows(IllegalTransitionException.class, () -> state(RECEIVED).cancel());
        assertThrows(IllegalTransitionException.class, () -> state(CANCELLED).cancel());
    }

    @Test
    void approvalRequiresSubmission() {
        assertThrows(IllegalTransitionException.class, () -> state(DRAFT).approve());
        assertThrows(IllegalTransitionException.class, () -> state(APPROVED).approve());
        assertEquals(DRAFT, state(SUBMITTED).returnToDraft());
    }

    @Test
    void supplierReturnsNeedReceivedGoods() {
        assertFalse(state(APPROVED).canReturnToSupplier());
        assertTrue(state(PARTIALLY_RECEIVED).canReturnToSupplier());
        assertTrue(state(RECEIVED).canReturnToSupplier());
    }
}
