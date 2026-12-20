package com.stockpilot.inventory;

/** The business document that caused a stock movement, e.g. ("GOODS_RECEIPT", 12, "GR-000012"). */
public record StockReference(String type, long id, String code) {
}
