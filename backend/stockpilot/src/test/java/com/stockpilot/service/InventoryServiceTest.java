package com.stockpilot.service;

import com.stockpilot.inventory.*;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.StockLevel;
import com.stockpilot.model.StockMovement;
import com.stockpilot.repository.InventoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class InventoryServiceTest {
    private final MemoryRepository repository = new MemoryRepository();
    private final StockEventPublisher publisher = new StockEventPublisher();
    private final List<StockEvent> events = new ArrayList<>();
    private final StockKey key = new StockKey(1, 2);
    private final StockReference reference = new StockReference("TEST", 1, "TEST-1");
    private final AuthenticatedUser user = new AuthenticatedUser(7, "test", "Test", "User",
            java.util.Set.of(), java.util.Set.of());
    private final InventoryService inventory = new InventoryService(repository,
            new WeightedAverageCostStrategy(), publisher, null, null, null);

    @BeforeEach void observe() {
        publisher.subscribe((connection, event) -> events.add(event));
    }

    private InventoryService.StockLocks lock() throws Exception {
        return inventory.lock(null, List.of(key));
    }

    private void receive(InventoryService.StockLocks locks, int quantity, String cost) throws Exception {
        inventory.receive(null, user, locks, key, quantity, new BigDecimal(cost),
                MovementType.PURCHASE_RECEIPT, reference, null);
    }

    @Test void receiptsComputeWeightedAverageAndRecordMovements() throws Exception {
        var locks = lock();
        receive(locks, 10, "5");
        receive(locks, 10, "7");
        assertEquals(20, locks.quantity(key));
        assertEquals(new BigDecimal("6.0000"), locks.averageCost(key));
        assertEquals(2, repository.movements.size());
        assertEquals(7, repository.movements.getLast().userId());
        assertEquals(20, repository.movements.getLast().quantityAfter());
    }

    @Test void issuePreservesCostAndPublishesMovement() throws Exception {
        var locks = lock();
        receive(locks, 10, "5");
        assertEquals(new BigDecimal("5.0000"), inventory.issue(null, user, locks, key, 4,
                MovementType.SALE, reference, null));
        assertEquals(6, locks.quantity(key));
        assertEquals(-4, repository.movements.getLast().quantityChange());
        assertEquals(MovementType.SALE, events.getLast().movementType());
    }

    @Test void insufficientStockLeavesPositionUnchanged() throws Exception {
        var locks = lock();
        receive(locks, 3, "2");
        assertThrows(BusinessRuleException.class, () -> inventory.issue(null, user, locks, key, 4,
                MovementType.SALE, reference, null));
        assertEquals(3, locks.quantity(key));
        assertEquals(1, repository.movements.size());
        assertEquals(1, events.size());
    }

    @Test void rejectsNonPositiveQuantities() throws Exception {
        var locks = lock();
        assertThrows(BusinessRuleException.class, () -> receive(locks, 0, "2"));
        assertThrows(BusinessRuleException.class, () -> inventory.issue(null, user, locks, key, -1,
                MovementType.SALE, reference, null));
        assertTrue(repository.movements.isEmpty());
        assertTrue(events.isEmpty());
    }

    @Test void stocktakeAdjustsInBothDirectionsAndSkipsUnchangedCounts() throws Exception {
        var locks = lock();
        receive(locks, 5, "2");
        assertEquals(3, inventory.adjustTo(null, user, locks, key, 8, reference, null));
        assertEquals(-6, inventory.adjustTo(null, user, locks, key, 2, reference, null));
        assertEquals(0, inventory.adjustTo(null, user, locks, key, 2, reference, null));
        assertEquals(2, locks.quantity(key));
        assertEquals(3, repository.movements.size());
        assertEquals(MovementType.ADJUSTMENT, repository.movements.getLast().type());
    }

    @Test void negativeCountIsRejected() throws Exception {
        var locks = lock();
        assertThrows(BusinessRuleException.class, () -> inventory.adjustTo(null, user, locks, key, -1,
                reference, null));
        assertTrue(repository.movements.isEmpty());
    }

    @Test void lowStockEventIdentifiesThresholdCrossing() throws Exception {
        repository.levels.put(key, new InventoryRepository.LockedLevel(10, 5, new BigDecimal("2")));
        var locks = lock();
        inventory.issue(null, user, locks, key, 5, MovementType.SALE, reference, null);
        inventory.issue(null, user, locks, key, 1, MovementType.SALE, reference, null);
        assertTrue(events.get(0).enteredLowStock());
        assertFalse(events.get(1).enteredLowStock());
    }

    private static class MemoryRepository implements InventoryRepository {
        final Map<StockKey, LockedLevel> levels = new HashMap<>();
        final List<MovementRecord> movements = new ArrayList<>();

        public Optional<PositionInfo> positionInfo(Connection c, StockKey key) {
            return Optional.of(new PositionInfo("SKU", "Product", true, "WH", true));
        }
        public void ensurePosition(Connection c, StockKey key) {
            levels.putIfAbsent(key, new LockedLevel(0, 0, BigDecimal.ZERO));
        }
        public Optional<LockedLevel> lockPosition(Connection c, StockKey key) {
            return Optional.ofNullable(levels.get(key));
        }
        public void updateQuantityAndCost(Connection c, StockKey key, int quantity, BigDecimal cost) {
            levels.put(key, new LockedLevel(quantity, levels.get(key).minimumQuantity(), cost));
        }
        public void updateMinimum(Connection c, StockKey key, int minimum) {
            var level = levels.get(key);
            levels.put(key, new LockedLevel(level.quantity(), minimum, level.averageCost()));
        }
        public void insertMovement(Connection c, MovementRecord movement) {
            movements.add(movement);
        }
        public List<StockLevel> stockLevels(Connection c, String search, Long warehouse, boolean lowOnly) {
            throw new UnsupportedOperationException();
        }
        public List<StockMovement> movements(Connection c, MovementFilter filter, int limit) {
            throw new UnsupportedOperationException();
        }
    }
}
