package com.stockpilot.service;

import java.util.List;

public record CustomerReturnInput(long saleId, String reason, List<CustomerReturnLineInput> lines) {
    public CustomerReturnInput {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
