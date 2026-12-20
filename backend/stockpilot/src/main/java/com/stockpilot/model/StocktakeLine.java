package com.stockpilot.model;

/**
 * {@code expectedQuantity} is the system quantity when the count started. On finalization the adjustment is
 * computed against the system quantity at that moment, stored in {@code finalSystemQuantity}.
 */
public record StocktakeLine(long id, long productId, String sku, String productName, int expectedQuantity,
                            Integer countedQuantity, Integer finalSystemQuantity, Integer adjustmentQuantity) {

    public Integer discrepancy() {
        return countedQuantity == null ? null : countedQuantity - expectedQuantity;
    }
}
