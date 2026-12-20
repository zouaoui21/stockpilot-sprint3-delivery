package com.stockpilot.inventory;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * newCost = (onHand × currentCost + received × receivedCost) / (onHand + received), rounded to 4 decimals.
 * When nothing is on hand the incoming cost becomes the new cost.
 */
public final class WeightedAverageCostStrategy implements CostingStrategy {
    public static final int COST_SCALE = 4;

    @Override
    public BigDecimal costAfterReceipt(int quantityOnHand, BigDecimal currentUnitCost,
                                       int receivedQuantity, BigDecimal receivedUnitCost) {
        if (receivedQuantity <= 0) {
            throw new IllegalArgumentException("The received quantity must be positive.");
        }
        if (receivedUnitCost == null || receivedUnitCost.signum() < 0) {
            throw new IllegalArgumentException("The received unit cost must be zero or greater.");
        }
        if (quantityOnHand <= 0 || currentUnitCost == null) {
            return receivedUnitCost.setScale(COST_SCALE, RoundingMode.HALF_UP);
        }
        BigDecimal existingValue = currentUnitCost.multiply(BigDecimal.valueOf(quantityOnHand));
        BigDecimal incomingValue = receivedUnitCost.multiply(BigDecimal.valueOf(receivedQuantity));
        BigDecimal totalQuantity = BigDecimal.valueOf((long) quantityOnHand + receivedQuantity);
        return existingValue.add(incomingValue).divide(totalQuantity, COST_SCALE, RoundingMode.HALF_UP);
    }

    @Override
    public String name() {
        return "Weighted average cost";
    }
}
