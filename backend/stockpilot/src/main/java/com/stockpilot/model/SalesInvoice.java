package com.stockpilot.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SalesInvoice(long id, String invoiceNumber, long saleId, String saleNumber, String customerName,
                           String warehouseName, BigDecimal totalAmount, LocalDateTime issuedAt, String soldBy) {
}
