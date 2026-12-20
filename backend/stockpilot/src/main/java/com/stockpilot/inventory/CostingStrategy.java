package com.stockpilot.inventory;

import java.math.BigDecimal;

/**
 * Strategy pattern: how the unit cost of a stock position evolves when goods come in.
 * The base version uses weighted average cost; FIFO/LIFO could be added later without touching services.
 */
public interface CostingStrategy {
    BigDecimal costAfterReceipt(int quantityOnHand, BigDecimal currentUnitCost,
                                int receivedQuantity, BigDecimal receivedUnitCost);

    String name();
}
