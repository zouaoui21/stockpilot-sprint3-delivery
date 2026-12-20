package com.stockpilot.model;

import java.math.BigDecimal;

/**
 * A supplier-order line. {@code returnedQuantity} counts units on supplier returns that are not cancelled,
 * so {@link #returnableQuantity()} never lets the same received unit be sent back twice.
 */
public record PurchaseOrderLine(long id, long orderId, long productId, String sku, String productName,
                                int orderedQuantity, int receivedQuantity, int returnedQuantity,
                                BigDecimal unitCost) {

    public int remainingQuantity() {
        return orderedQuantity - receivedQuantity;
    }

    public int returnableQuantity() {
        return receivedQuantity - returnedQuantity;
    }

    public BigDecimal lineTotal() {
        return unitCost.multiply(BigDecimal.valueOf(orderedQuantity));
    }
}
