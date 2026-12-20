package com.stockpilot.inventory;

import java.util.Comparator;

/**
 * Identifies one product–warehouse stock position. The natural order is the lock order: every operation locks
 * its positions sorted this way, so two concurrent transactions never wait on each other in a cycle.
 */
public record StockKey(long productId, long warehouseId) implements Comparable<StockKey> {
    private static final Comparator<StockKey> ORDER =
            Comparator.comparingLong(StockKey::productId).thenComparingLong(StockKey::warehouseId);

    @Override
    public int compareTo(StockKey other) {
        return ORDER.compare(this, other);
    }
}
