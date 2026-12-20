package com.stockpilot.service;

import com.stockpilot.model.MovementType;

import java.time.LocalDate;

/** Every field is optional; null means "no filter". Dates are inclusive. */
public record MovementFilter(LocalDate from, LocalDate to, String productSearch, Long warehouseId,
                             MovementType type, String userSearch) {
    public static MovementFilter none() {
        return new MovementFilter(null, null, null, null, null, null);
    }
}
