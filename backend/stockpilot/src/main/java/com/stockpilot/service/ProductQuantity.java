package com.stockpilot.service;

/** A product and a quantity, used by sales and transfers. */
public record ProductQuantity(long productId, int quantity) {
}
