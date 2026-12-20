package com.stockpilot.inventory;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class WeightedAverageCostStrategyTest {
    private final CostingStrategy strategy = new WeightedAverageCostStrategy();

    @Test
    void firstReceiptSetsTheCost() {
        assertEquals(new BigDecimal("10.0000"), strategy.costAfterReceipt(0, BigDecimal.ZERO, 30, new BigDecimal("10")));
    }

    @Test
    void laterReceiptsAreWeightedByQuantity() {
        assertEquals(new BigDecimal("11.0000"),
                strategy.costAfterReceipt(30, new BigDecimal("10"), 20, new BigDecimal("12.5")));
    }

    @Test
    void roundsToFourDecimals() {
        assertEquals(new BigDecimal("3.3333"), strategy.costAfterReceipt(2, new BigDecimal("3"), 1, new BigDecimal("4")));
    }

    @Test
    void receivingAtTheCurrentCostKeepsTheCost() {
        assertEquals(new BigDecimal("7.2500"),
                strategy.costAfterReceipt(8, new BigDecimal("7.25"), 3, new BigDecimal("7.25")));
    }

    @Test
    void rejectsInvalidReceipts() {
        assertThrows(IllegalArgumentException.class, () -> strategy.costAfterReceipt(1, BigDecimal.ONE, 0, BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class,
                () -> strategy.costAfterReceipt(1, BigDecimal.ONE, 1, new BigDecimal("-1")));
    }
}
