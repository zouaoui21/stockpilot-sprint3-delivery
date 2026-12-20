package com.stockpilot.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record GoodsReceipt(long id, String receiptNumber, long orderId, String orderNumber, String supplierName,
                           String warehouseName, String receivedBy, LocalDateTime receivedAt,
                           int totalUnits, BigDecimal totalCost, String notes) {
}
