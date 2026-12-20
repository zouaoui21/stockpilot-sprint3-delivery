package com.stockpilot.repository;

import com.stockpilot.inventory.StockKey;
import com.stockpilot.inventory.StockReference;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.StockLevel;
import com.stockpilot.model.StockMovement;
import com.stockpilot.service.MovementFilter;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface InventoryRepository {

    record PositionInfo(String sku, String productName, boolean productActive,
                        String warehouseCode, boolean warehouseActive) {
    }

    record LockedLevel(int quantity, int minimumQuantity, BigDecimal averageCost) {
    }

    record MovementRecord(MovementType type, StockKey key, int quantityChange, int quantityAfter,
                          BigDecimal unitCost, StockReference reference, String reason, long userId) {
    }

    /** Product and warehouse labels and status; empty when either record does not exist. */
    Optional<PositionInfo> positionInfo(Connection connection, StockKey key) throws SQLException;

    /** Creates the stock_levels row with zero quantity when it does not exist yet. */
    void ensurePosition(Connection connection, StockKey key) throws SQLException;

    /** SELECT … FOR UPDATE on the stock_levels row only. */
    Optional<LockedLevel> lockPosition(Connection connection, StockKey key) throws SQLException;

    void updateQuantityAndCost(Connection connection, StockKey key, int quantity, BigDecimal averageCost)
            throws SQLException;

    void updateMinimum(Connection connection, StockKey key, int minimumQuantity) throws SQLException;

    void insertMovement(Connection connection, MovementRecord movement) throws SQLException;

    List<StockLevel> stockLevels(Connection connection, String search, Long warehouseId, boolean lowOnly)
            throws SQLException;

    List<StockMovement> movements(Connection connection, MovementFilter filter, int limit) throws SQLException;
}
