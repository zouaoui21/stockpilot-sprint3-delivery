package com.stockpilot.model;

import java.time.LocalDateTime;

public record Stocktake(long id, String stocktakeNumber, long warehouseId, String warehouseName,
                        StocktakeStatus status, String notes, String startedBy, LocalDateTime startedAt,
                        LocalDateTime finalizedAt, int lineCount, int countedLines, int adjustedLines) {
}
