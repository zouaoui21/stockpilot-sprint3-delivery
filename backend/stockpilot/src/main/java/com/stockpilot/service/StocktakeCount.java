package com.stockpilot.service;

/** @param countedQuantity null clears the count (the line will not be adjusted) */
public record StocktakeCount(long lineId, Integer countedQuantity) {
}
