package com.stockpilot.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Sale(long id, String saleNumber, String invoiceNumber, long warehouseId, String warehouseName,
                   Long customerId, String customerName, BigDecimal totalAmount, String soldBy,
                   LocalDateTime soldAt) {
}
