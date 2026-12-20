package com.stockpilot.model;

import java.math.BigDecimal;

/**
 * Quantity of one product in one warehouse, with the product's total across all warehouses.
 * {@code tracked} is false when the product has never been stocked or configured in that warehouse.
 */
public record StockLevel(long productId, String sku, String productName,
                         long warehouseId, String warehouseCode, String warehouseName,
                         int quantity, int minimumQuantity, BigDecimal averageCost, int productTotal,
                         boolean tracked) {

    public boolean low() {
        return tracked && quantity <= minimumQuantity;
    }

    public BigDecimal stockValue() {
        return averageCost.multiply(BigDecimal.valueOf(quantity));
    }

    public String status() {
        if (!tracked) {
            return "Not stocked here";
        }
        if (quantity == 0) {
            return "Out of stock";
        }
        return low() ? "Low stock" : "OK";
    }
}
