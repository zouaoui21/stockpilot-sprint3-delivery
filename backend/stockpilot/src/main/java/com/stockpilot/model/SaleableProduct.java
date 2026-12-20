package com.stockpilot.model;

import java.math.BigDecimal;

/** An active product with its current price and the quantity available in one warehouse. */
public record SaleableProduct(long productId, String sku, String name, BigDecimal salePrice, int available) {
    @Override
    public String toString() {
        return sku + " — " + name;
    }
}
