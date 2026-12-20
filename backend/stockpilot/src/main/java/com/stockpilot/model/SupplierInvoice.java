package com.stockpilot.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record SupplierInvoice(long id, long supplierId, String supplierName, Long orderId, String orderNumber,
                              String reference, LocalDate invoiceDate, BigDecimal amount,
                              String recordedBy, LocalDateTime recordedAt) {
}
