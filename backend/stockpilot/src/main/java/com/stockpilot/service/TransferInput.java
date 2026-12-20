package com.stockpilot.service;

import java.util.List;

public record TransferInput(Long sourceWarehouseId, Long destinationWarehouseId, String notes,
                            List<ProductQuantity> lines) {
    public TransferInput {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
