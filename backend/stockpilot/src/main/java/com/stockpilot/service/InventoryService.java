package com.stockpilot.service;

import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.inventory.CostingStrategy;
import com.stockpilot.inventory.StockEvent;
import com.stockpilot.inventory.StockEventPublisher;
import com.stockpilot.inventory.StockKey;
import com.stockpilot.inventory.StockReference;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.StockLevel;
import com.stockpilot.model.StockMovement;
import com.stockpilot.repository.InventoryRepository;
import com.stockpilot.repository.InventoryRepository.LockedLevel;
import com.stockpilot.repository.InventoryRepository.MovementRecord;
import com.stockpilot.repository.InventoryRepository.PositionInfo;
import com.stockpilot.security.SessionContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The inventory engine. It is the only code that changes stock_levels. Every change:
 * <ol>
 *     <li>works on positions locked beforehand with {@link #lock} (in a fixed order, avoiding deadlocks);</li>
 *     <li>updates quantity and, for incoming goods, the unit cost through the {@link CostingStrategy};</li>
 *     <li>writes an immutable stock movement with user, type, quantity and business reference;</li>
 *     <li>publishes a {@link StockEvent} so observers (low-stock alerts) react in the same transaction.</li>
 * </ol>
 * Business services call it inside their own transaction; controllers never call the stock-changing methods.
 */
public class InventoryService extends ServiceSupport {
    static final int MOVEMENT_LIST_LIMIT = 500;
    static final int MAX_MINIMUM = 1_000_000;

    private final InventoryRepository repository;
    private final CostingStrategy costing;
    private final StockEventPublisher publisher;

    public InventoryService(InventoryRepository repository, CostingStrategy costing, StockEventPublisher publisher,
                            ConnectionProvider connections, TransactionManager transactions, SessionContext session) {
        super(connections, transactions, session);
        this.repository = repository;
        this.costing = costing;
        this.publisher = publisher;
    }

    // ---------------------------------------------------------------- queries

    public List<StockLevel> stockLevels(String search, Long warehouseId, boolean lowOnly) {
        authorize("INVENTORY_VIEW");
        return read(c -> repository.stockLevels(c, search, warehouseId, lowOnly));
    }

    public List<StockMovement> movements(MovementFilter filter) {
        authorize("MOVEMENT_VIEW");
        MovementFilter effective = filter == null ? MovementFilter.none() : filter;
        if (effective.from() != null && effective.to() != null && effective.to().isBefore(effective.from())) {
            throw new BusinessRuleException("The end date cannot be before the start date.");
        }
        return read(c -> repository.movements(c, effective, MOVEMENT_LIST_LIMIT));
    }

    public void setMinimumQuantity(long productId, long warehouseId, int minimumQuantity) {
        AuthenticatedUser user = authorize("STOCK_THRESHOLD_EDIT");
        if (minimumQuantity < 0 || minimumQuantity > MAX_MINIMUM) {
            throw new BusinessRuleException("The minimum quantity must be between 0 and " + MAX_MINIMUM + ".");
        }
        write(c -> {
            StockKey key = new StockKey(productId, warehouseId);
            StockLocks locks = lock(c, List.of(key));
            Position position = locks.position(key);
            int previousMinimum = position.minimumQuantity;
            repository.updateMinimum(c, key, minimumQuantity);
            position.minimumQuantity = minimumQuantity;
            publisher.publish(c, new StockEvent(productId, position.info.sku(), position.info.productName(),
                    warehouseId, position.info.warehouseCode(), null, null,
                    position.quantity, position.quantity, previousMinimum, minimumQuantity));
            return user.id();
        });
    }

    // ------------------------------------------------- operations (inside a transaction)

    /**
     * Locks the given positions in a deterministic order, creating missing rows. Fails if a product or warehouse
     * does not exist or if a warehouse is inactive (an inactive warehouse cannot receive new operations).
     */
    public StockLocks lock(Connection c, Collection<StockKey> keys) throws SQLException {
        StockLocks locks = new StockLocks();
        for (StockKey key : new TreeSet<>(keys)) {
            PositionInfo info = repository.positionInfo(c, key).orElseThrow(
                    () -> new BusinessRuleException("A selected product or warehouse no longer exists."));
            if (!info.warehouseActive()) {
                throw new BusinessRuleException("Warehouse " + info.warehouseCode()
                        + " is inactive and cannot receive new operations.");
            }
            repository.ensurePosition(c, key);
            LockedLevel level = repository.lockPosition(c, key).orElseThrow(
                    () -> new SQLException("The stock position could not be locked."));
            locks.positions.put(key, new Position(info, level.quantity(), level.minimumQuantity(), level.averageCost()));
        }
        return locks;
    }

    /** Adds stock and recalculates the unit cost. Returns the new average cost. */
    public BigDecimal receive(Connection c, AuthenticatedUser user, StockLocks locks, StockKey key, int quantity,
                              BigDecimal unitCost, MovementType type, StockReference reference, String reason)
            throws SQLException {
        requirePositive(quantity);
        Position position = locks.position(key);
        BigDecimal newCost = costing.costAfterReceipt(position.quantity, position.averageCost, quantity, unitCost);
        int newQuantity = Math.addExact(position.quantity, quantity);
        apply(c, user, key, position, newQuantity, newCost, quantity, unitCost, type, reference, reason);
        return newCost;
    }

    /** Removes stock at the current average cost. Refuses to go below zero. Returns the unit cost used. */
    public BigDecimal issue(Connection c, AuthenticatedUser user, StockLocks locks, StockKey key, int quantity,
                            MovementType type, StockReference reference, String reason) throws SQLException {
        requirePositive(quantity);
        Position position = locks.position(key);
        if (position.quantity < quantity) {
            throw new BusinessRuleException("Not enough stock for " + position.info.sku() + " (" + position.info.productName()
                    + ") in " + position.info.warehouseCode() + ": " + position.quantity + " available, "
                    + quantity + " requested.");
        }
        BigDecimal cost = position.averageCost;
        apply(c, user, key, position, position.quantity - quantity, cost, -quantity, cost, type, reference, reason);
        return cost;
    }

    /** Sets the quantity to a counted value with an ADJUSTMENT movement. Returns the signed difference. */
    public int adjustTo(Connection c, AuthenticatedUser user, StockLocks locks, StockKey key, int countedQuantity,
                        StockReference reference, String reason) throws SQLException {
        if (countedQuantity < 0) {
            throw new BusinessRuleException("A counted quantity cannot be negative.");
        }
        Position position = locks.position(key);
        int difference = countedQuantity - position.quantity;
        if (difference > 0) {
            receive(c, user, locks, key, difference, position.averageCost, MovementType.ADJUSTMENT, reference, reason);
        } else if (difference < 0) {
            issue(c, user, locks, key, -difference, MovementType.ADJUSTMENT, reference, reason);
        }
        return difference;
    }

    private void apply(Connection c, AuthenticatedUser user, StockKey key, Position position, int newQuantity,
                       BigDecimal newCost, int change, BigDecimal movementCost, MovementType type,
                       StockReference reference, String reason) throws SQLException {
        int previousQuantity = position.quantity;
        repository.updateQuantityAndCost(c, key, newQuantity, newCost);
        repository.insertMovement(c, new MovementRecord(type, key, change, newQuantity, movementCost, reference,
                reason, user.id()));
        position.quantity = newQuantity;
        position.averageCost = newCost;
        publisher.publish(c, new StockEvent(key.productId(), position.info.sku(), position.info.productName(),
                key.warehouseId(), position.info.warehouseCode(), type, reference.code(), previousQuantity,
                newQuantity, position.minimumQuantity, position.minimumQuantity));
    }

    private static void requirePositive(int quantity) {
        if (quantity <= 0) {
            throw new BusinessRuleException("Quantities must be greater than zero.");
        }
    }

    // ------------------------------------------------------------ lock handles

    /** Positions locked in the current transaction, with their in-transaction values. */
    public static final class StockLocks {
        private final Map<StockKey, Position> positions = new LinkedHashMap<>();

        Position position(StockKey key) {
            Position position = positions.get(key);
            if (position == null) {
                throw new IllegalStateException("Stock position " + key + " must be locked before it is changed.");
            }
            return position;
        }

        public int quantity(StockKey key) {
            return position(key).quantity;
        }

        public BigDecimal averageCost(StockKey key) {
            return position(key).averageCost;
        }

        public boolean productActive(StockKey key) {
            return position(key).info.productActive();
        }

        public String label(StockKey key) {
            Position position = position(key);
            return position.info.sku() + " (" + position.info.productName() + ")";
        }
    }

    static final class Position {
        final PositionInfo info;
        int quantity;
        int minimumQuantity;
        BigDecimal averageCost;

        Position(PositionInfo info, int quantity, int minimumQuantity, BigDecimal averageCost) {
            this.info = info;
            this.quantity = quantity;
            this.minimumQuantity = minimumQuantity;
            this.averageCost = averageCost;
        }
    }
}
