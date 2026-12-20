package com.stockpilot.service;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SupplierInvoiceInput(Long supplierId, Long orderId, String reference, LocalDate invoiceDate,
                                   BigDecimal amount) {
}
