package com.stockpilot.repository;

import com.stockpilot.inventory.StockKey;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.StockLevel;
import com.stockpilot.model.StockMovement;
import com.stockpilot.service.MovementFilter;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.stockpilot.repository.JdbcSupport.*;

public class JdbcInventoryRepository implements InventoryRepository {

    @Override
    public Optional<PositionInfo> positionInfo(Connection c, StockKey key) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT p.sku, p.name, p.active product_active, w.code, w.active warehouse_active
                FROM products p CROSS JOIN warehouses w
                WHERE p.id=? AND w.id=?""")) {
            s.setLong(1, key.productId());
            s.setLong(2, key.warehouseId());
            try (ResultSet r = s.executeQuery()) {
                if (!r.next()) {
                    return Optional.empty();
                }
                return Optional.of(new PositionInfo(r.getString("sku"), r.getString("name"),
                        r.getBoolean("product_active"), r.getString("code"), r.getBoolean("warehouse_active")));
            }
        }
    }

    @Override
    public void ensurePosition(Connection c, StockKey key) throws SQLException {
        update(c, """
                INSERT INTO stock_levels (product_id, warehouse_id, quantity, minimum_quantity, average_cost)
                VALUES (?, ?, 0, 0, 0)
                ON DUPLICATE KEY UPDATE product_id=product_id""", key.productId(), key.warehouseId());
    }

    @Override
    public Optional<LockedLevel> lockPosition(Connection c, StockKey key) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT quantity, minimum_quantity, average_cost FROM stock_levels
                WHERE product_id=? AND warehouse_id=? FOR UPDATE""")) {
            s.setLong(1, key.productId());
            s.setLong(2, key.warehouseId());
            try (ResultSet r = s.executeQuery()) {
                if (!r.next()) {
                    return Optional.empty();
                }
                return Optional.of(new LockedLevel(r.getInt("quantity"), r.getInt("minimum_quantity"),
                        r.getBigDecimal("average_cost")));
            }
        }
    }

    @Override
    public void updateQuantityAndCost(Connection c, StockKey key, int quantity, BigDecimal averageCost)
            throws SQLException {
        int rows = update(c, "UPDATE stock_levels SET quantity=?, average_cost=? WHERE product_id=? AND warehouse_id=?",
                quantity, averageCost, key.productId(), key.warehouseId());
        if (rows != 1) {
            throw new SQLException("The stock position no longer exists.");
        }
    }

    @Override
    public void updateMinimum(Connection c, StockKey key, int minimumQuantity) throws SQLException {
        update(c, "UPDATE stock_levels SET minimum_quantity=? WHERE product_id=? AND warehouse_id=?",
                minimumQuantity, key.productId(), key.warehouseId());
    }

    @Override
    public void insertMovement(Connection c, MovementRecord m) throws SQLException {
        insert(c, """
                INSERT INTO stock_movements (movement_type, product_id, warehouse_id, quantity_change, quantity_after,
                    unit_cost, reference_type, reference_id, reference_code, reason, user_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                m.type().name(), m.key().productId(), m.key().warehouseId(), m.quantityChange(), m.quantityAfter(),
                m.unitCost(), m.reference().type(), m.reference().id(), m.reference().code(), m.reason(), m.userId());
    }

    @Override
    public List<StockLevel> stockLevels(Connection c, String search, Long warehouseId, boolean lowOnly)
            throws SQLException {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
                SELECT p.id product_id, p.sku, p.name product_name, w.id warehouse_id, w.code warehouse_code,
                       w.name warehouse_name, COALESCE(s.quantity, 0) quantity,
                       COALESCE(s.minimum_quantity, 0) minimum_quantity, COALESCE(s.average_cost, 0) average_cost,
                       (SELECT COALESCE(SUM(t.quantity), 0) FROM stock_levels t WHERE t.product_id=p.id) product_total,
                       s.product_id IS NOT NULL tracked
                FROM products p
                CROSS JOIN warehouses w
                LEFT JOIN stock_levels s ON s.product_id=p.id AND s.warehouse_id=w.id
                WHERE w.active=TRUE AND (p.active=TRUE OR COALESCE(s.quantity, 0) > 0)
                  AND (p.sku LIKE ? OR p.name LIKE ? OR COALESCE(p.barcode, '') LIKE ?)
                """);
        String pattern = like(search);
        params.add(pattern);
        params.add(pattern);
        params.add(pattern);
        if (warehouseId != null) {
            // One warehouse: list every active product so thresholds can be set before the first receipt.
            sql.append(" AND w.id=?");
            params.add(warehouseId);
        } else {
            // All warehouses: only positions that exist, otherwise every product × warehouse pair would be listed.
            sql.append(" AND s.product_id IS NOT NULL");
        }
        if (lowOnly) {
            sql.append(" AND s.product_id IS NOT NULL AND s.quantity <= s.minimum_quantity");
        }
        sql.append(" ORDER BY p.name, w.code");
        try (PreparedStatement s = c.prepareStatement(sql.toString())) {
            bind(s, params);
            try (ResultSet r = s.executeQuery()) {
                List<StockLevel> levels = new ArrayList<>();
                while (r.next()) {
                    levels.add(new StockLevel(r.getLong("product_id"), r.getString("sku"), r.getString("product_name"),
                            r.getLong("warehouse_id"), r.getString("warehouse_code"), r.getString("warehouse_name"),
                            r.getInt("quantity"), r.getInt("minimum_quantity"), r.getBigDecimal("average_cost"),
                            r.getInt("product_total"), r.getBoolean("tracked")));
                }
                return levels;
            }
        }
    }

    @Override
    public List<StockMovement> movements(Connection c, MovementFilter filter, int limit) throws SQLException {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
                SELECT m.id, m.created_at, m.movement_type, m.product_id, p.sku, p.name product_name,
                       w.code warehouse_code, m.quantity_change, m.quantity_after, m.unit_cost, m.reference_code,
                       m.reason, u.username
                FROM stock_movements m
                JOIN products p ON p.id=m.product_id
                JOIN warehouses w ON w.id=m.warehouse_id
                JOIN users u ON u.id=m.user_id
                WHERE 1=1
                """);
        if (filter.from() != null) {
            sql.append(" AND m.created_at >= ?");
            params.add(filter.from().atStartOfDay());
        }
        if (filter.to() != null) {
            sql.append(" AND m.created_at < ?");
            params.add(filter.to().plusDays(1).atStartOfDay());
        }
        if (filter.productSearch() != null && !filter.productSearch().isBlank()) {
            sql.append(" AND (p.sku LIKE ? OR p.name LIKE ?)");
            params.add(like(filter.productSearch()));
            params.add(like(filter.productSearch()));
        }
        if (filter.warehouseId() != null) {
            sql.append(" AND m.warehouse_id=?");
            params.add(filter.warehouseId());
        }
        if (filter.type() != null) {
            sql.append(" AND m.movement_type=?");
            params.add(filter.type().name());
        }
        if (filter.userSearch() != null && !filter.userSearch().isBlank()) {
            sql.append(" AND (u.username LIKE ? OR CONCAT(u.first_name, ' ', u.last_name) LIKE ?)");
            params.add(like(filter.userSearch()));
            params.add(like(filter.userSearch()));
        }
        sql.append(" ORDER BY m.created_at DESC, m.id DESC LIMIT ?");
        params.add(limit);
        try (PreparedStatement s = c.prepareStatement(sql.toString())) {
            bind(s, params);
            try (ResultSet r = s.executeQuery()) {
                List<StockMovement> movements = new ArrayList<>();
                while (r.next()) {
                    movements.add(new StockMovement(r.getLong("id"), dateTime(r, "created_at"),
                            MovementType.valueOf(r.getString("movement_type")), r.getLong("product_id"),
                            r.getString("sku"), r.getString("product_name"), r.getString("warehouse_code"),
                            r.getInt("quantity_change"), r.getInt("quantity_after"), r.getBigDecimal("unit_cost"),
                            r.getString("reference_code"), r.getString("reason"), r.getString("username")));
                }
                return movements;
            }
        }
    }
}
