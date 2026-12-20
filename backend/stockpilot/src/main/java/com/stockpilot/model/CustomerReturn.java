package com.stockpilot.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CustomerReturn(long id, String returnNumber, String saleNumber, String invoiceNumber,
                             String warehouseName, String reason, BigDecimal refundAmount, String createdBy,
                             LocalDateTime createdAt, int totalUnits, int restockedUnits) {
}
