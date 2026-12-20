package com.stockpilot.model;

import java.time.LocalDateTime;

public record SupplierReturn(long id, String returnNumber, long orderId, String orderNumber, String supplierName,
                             long warehouseId, String warehouseName, SupplierReturnStatus status, String reason, String createdBy,
                             LocalDateTime createdAt, LocalDateTime dispatchedAt, int totalUnits) {
}
