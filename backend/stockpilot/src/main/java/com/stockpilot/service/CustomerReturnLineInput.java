package com.stockpilot.service;

/** @param restock true when the returned goods are resellable and go back into stock */
public record CustomerReturnLineInput(long saleLineId, int quantity, boolean restock) {
}
