package com.stockpilot.model;

import java.math.BigDecimal;

/** Read-only line used to display the detail of receipts, transfers and returns. */
public record DocumentLine(String sku, String productName, int quantity, BigDecimal unitAmount, String note) {
}
