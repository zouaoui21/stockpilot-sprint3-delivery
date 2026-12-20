package com.stockpilot.service;

import java.util.List;

/** @param customerId null for an anonymous counter sale */
public record SaleInput(Long warehouseId, Long customerId, List<ProductQuantity> lines) {
    public SaleInput {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
