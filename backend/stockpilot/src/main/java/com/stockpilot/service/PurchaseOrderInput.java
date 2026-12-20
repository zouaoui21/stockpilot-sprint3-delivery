package com.stockpilot.service;

import java.time.LocalDate;
import java.util.List;

public record PurchaseOrderInput(Long supplierId, Long warehouseId, LocalDate expectedDate, String notes,
                                 List<PurchaseOrderLineInput> lines) {
    public PurchaseOrderInput {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
