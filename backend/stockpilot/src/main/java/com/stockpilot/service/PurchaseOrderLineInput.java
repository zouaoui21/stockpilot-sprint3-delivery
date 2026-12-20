package com.stockpilot.service;

import java.math.BigDecimal;

public record PurchaseOrderLineInput(long productId, int quantity, BigDecimal unitCost) {
}
