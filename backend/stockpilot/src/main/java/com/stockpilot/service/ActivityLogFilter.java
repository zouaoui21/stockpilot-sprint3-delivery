package com.stockpilot.service;

import java.time.LocalDate;

/** Every field is optional; null means "no filter". Dates are inclusive. */
public record ActivityLogFilter(LocalDate from, LocalDate to, String userSearch, String textSearch) {
    public static ActivityLogFilter none() {
        return new ActivityLogFilter(null, null, null, null);
    }
}
