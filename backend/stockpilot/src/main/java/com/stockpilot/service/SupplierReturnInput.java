package com.stockpilot.service;

import java.util.List;

public record SupplierReturnInput(long orderId, String reason, List<SupplierReturnLineInput> lines) {
    public SupplierReturnInput {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
