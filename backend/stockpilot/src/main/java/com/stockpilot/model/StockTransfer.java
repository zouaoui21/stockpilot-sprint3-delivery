package com.stockpilot.model;

import java.time.LocalDateTime;

public record StockTransfer(long id, String transferNumber, String sourceWarehouse, String destinationWarehouse,
                            String notes, String createdBy, LocalDateTime createdAt, int totalUnits) {
}
