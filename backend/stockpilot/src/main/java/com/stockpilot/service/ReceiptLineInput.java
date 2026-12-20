package com.stockpilot.service;

import java.math.BigDecimal;

/** @param unitCost actual cost on the delivery; null keeps the cost agreed on the order line */
public record ReceiptLineInput(long orderLineId, int quantity, BigDecimal unitCost) {
}
