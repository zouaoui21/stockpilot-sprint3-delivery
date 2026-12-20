package com.stockpilot.model;

import java.math.BigDecimal;

/** A completed sale line. Price and cost are the values at sale time, kept for margin history. */
public record SaleLine(long id, long saleId, long productId, String sku, String productName,
                       int quantity, int returnedQuantity, BigDecimal unitPrice, BigDecimal unitCost,
                       BigDecimal lineTotal) {

    public int returnableQuantity() {
        return quantity - returnedQuantity;
    }
}
