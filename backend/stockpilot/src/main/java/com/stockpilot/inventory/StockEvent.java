package com.stockpilot.inventory;

import com.stockpilot.model.MovementType;

/**
 * Published after a stock position changes, either by a movement or by a new minimum threshold.
 * {@code movementType} is null for a threshold change.
 */
public record StockEvent(long productId, String sku, String productName,
                         long warehouseId, String warehouseCode,
                         MovementType movementType, String referenceCode,
                         int previousQuantity, int newQuantity,
                         int previousMinimum, int minimum) {

    public boolean wasLow() {
        return previousQuantity <= previousMinimum;
    }

    public boolean isLow() {
        return newQuantity <= minimum;
    }

    /** True only when the position enters the low zone, so one alert is raised per crossing. */
    public boolean enteredLowStock() {
        return isLow() && !wasLow();
    }
}
