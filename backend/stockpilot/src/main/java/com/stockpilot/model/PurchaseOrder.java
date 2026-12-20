package com.stockpilot.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PurchaseOrder(long id, String orderNumber, long supplierId, String supplierName,
                            long warehouseId, String warehouseName, PurchaseOrderStatus status,
                            LocalDate orderDate, LocalDate expectedDate, String notes, String createdBy,
                            BigDecimal totalAmount, int orderedUnits, int receivedUnits) {
}
