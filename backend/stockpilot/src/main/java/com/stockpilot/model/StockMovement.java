package com.stockpilot.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One immutable line of the stock history. */
public record StockMovement(long id, LocalDateTime createdAt, MovementType type,
                            long productId, String sku, String productName, String warehouseCode,
                            int quantityChange, int quantityAfter, BigDecimal unitCost,
                            String referenceCode, String reason, String username) {
}
