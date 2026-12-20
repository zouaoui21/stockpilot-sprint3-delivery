package com.stockpilot.repository;

import com.stockpilot.model.CustomerReturn;
import com.stockpilot.model.DocumentLine;
import com.stockpilot.model.StockTransfer;
import com.stockpilot.model.Stocktake;
import com.stockpilot.model.StocktakeLine;
import com.stockpilot.model.StocktakeStatus;
import com.stockpilot.model.SupplierReturn;
import com.stockpilot.model.SupplierReturnStatus;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.stockpilot.repository.JdbcSupport.*;

public class JdbcOperationsRepository implements OperationsRepository {

    @FunctionalInterface
    private interface RowMapper<T> {
        T map(ResultSet results) throws SQLException;
    }

    private static <T> List<T> query(Connection c, String sql, List<?> params, RowMapper<T> mapper) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(sql)) {
            bind(s, params);
            try (ResultSet r = s.executeQuery()) {
                List<T> rows = new ArrayList<>();
                while (r.next()) {
                    rows.add(mapper.map(r));
                }
                return rows;
            }
        }
    }

    private static List<DocumentLine> documentLines(Connection c, String sql, long id) throws SQLException {
        return query(c, sql, List.of(id), r -> new DocumentLine(r.getString("sku"), r.getString("name"),
                r.getInt("quantity"), r.getBigDecimal("unit_amount"), r.getString("note")));
    }

    // -------------------------------------------------------------- transfers

    @Override
    public DocumentId insertTransfer(Connection c, long sourceId, long destinationId, String notes, long userId)
            throws SQLException {
        long id = insert(c, """
                INSERT INTO stock_transfers (source_warehouse_id, destination_warehouse_id, notes, created_by)
                VALUES (?, ?, ?, ?)""", sourceId, destinationId, notes, userId);
        return new DocumentId(id, assignNumber(c, "stock_transfers", "transfer_number", id, "TR"));
    }

    @Override
    public void insertTransferLine(Connection c, long transferId, long productId, int quantity, BigDecimal unitCost)
            throws SQLException {
        insert(c, "INSERT INTO stock_transfer_lines (transfer_id, product_id, quantity, unit_cost) VALUES (?, ?, ?, ?)",
                transferId, productId, quantity, unitCost);
    }

    @Override
    public List<StockTransfer> transfers(Connection c, String search) throws SQLException {
        return query(c, """
                SELECT t.id, t.transfer_number, ws.name source_name, wd.name destination_name, t.notes, u.username,
                       t.created_at, COALESCE(x.units, 0) units
                FROM stock_transfers t
                JOIN warehouses ws ON ws.id=t.source_warehouse_id
                JOIN warehouses wd ON wd.id=t.destination_warehouse_id
                JOIN users u ON u.id=t.created_by
                LEFT JOIN (SELECT transfer_id, SUM(quantity) units FROM stock_transfer_lines GROUP BY transfer_id) x
                       ON x.transfer_id=t.id
                WHERE (t.transfer_number LIKE ? OR ws.name LIKE ? OR wd.name LIKE ?)
                ORDER BY t.id DESC LIMIT 500""", List.of(like(search), like(search), like(search)),
                r -> new StockTransfer(r.getLong("id"), r.getString("transfer_number"), r.getString("source_name"),
                        r.getString("destination_name"), r.getString("notes"), r.getString("username"),
                        dateTime(r, "created_at"), r.getInt("units")));
    }

    @Override
    public List<DocumentLine> transferLines(Connection c, long transferId) throws SQLException {
        return documentLines(c, """
                SELECT p.sku, p.name, l.quantity, l.unit_cost unit_amount, NULL note FROM stock_transfer_lines l
                JOIN products p ON p.id=l.product_id WHERE l.transfer_id=? ORDER BY l.id""", transferId);
    }

    // -------------------------------------------------------- customer returns

    @Override
    public DocumentId insertCustomerReturn(Connection c, long saleId, long warehouseId, String reason,
                                           BigDecimal refundAmount, long userId) throws SQLException {
        long id = insert(c, """
                INSERT INTO customer_returns (sale_id, warehouse_id, reason, refund_amount, created_by)
                VALUES (?, ?, ?, ?, ?)""", saleId, warehouseId, reason, refundAmount, userId);
        return new DocumentId(id, assignNumber(c, "customer_returns", "return_number", id, "CR"));
    }

    @Override
    public void insertCustomerReturnLine(Connection c, long returnId, long saleLineId, long productId, int quantity,
                                         boolean restock, BigDecimal refundAmount) throws SQLException {
        insert(c, """
                INSERT INTO customer_return_lines (customer_return_id, sale_line_id, product_id, quantity, restock, refund_amount)
                VALUES (?, ?, ?, ?, ?, ?)""", returnId, saleLineId, productId, quantity, restock, refundAmount);
    }

    @Override
    public List<CustomerReturn> customerReturns(Connection c, String search) throws SQLException {
        return query(c, """
                SELECT r.id, r.return_number, s.sale_number, i.invoice_number, w.name warehouse_name, r.reason,
                       r.refund_amount, u.username, r.created_at, COALESCE(x.units, 0) units,
                       COALESCE(x.restocked, 0) restocked
                FROM customer_returns r
                JOIN sales s ON s.id=r.sale_id
                LEFT JOIN sales_invoices i ON i.sale_id=s.id
                JOIN warehouses w ON w.id=r.warehouse_id
                JOIN users u ON u.id=r.created_by
                LEFT JOIN (SELECT customer_return_id, SUM(quantity) units,
                                  SUM(CASE WHEN restock THEN quantity ELSE 0 END) restocked
                           FROM customer_return_lines GROUP BY customer_return_id) x ON x.customer_return_id=r.id
                WHERE (r.return_number LIKE ? OR s.sale_number LIKE ? OR COALESCE(i.invoice_number, '') LIKE ?)
                ORDER BY r.id DESC LIMIT 500""", List.of(like(search), like(search), like(search)),
                r -> new CustomerReturn(r.getLong("id"), r.getString("return_number"), r.getString("sale_number"),
                        r.getString("invoice_number"), r.getString("warehouse_name"), r.getString("reason"),
                        r.getBigDecimal("refund_amount"), r.getString("username"), dateTime(r, "created_at"),
                        r.getInt("units"), r.getInt("restocked")));
    }

    @Override
    public List<DocumentLine> customerReturnLines(Connection c, long returnId) throws SQLException {
        return documentLines(c, """
                SELECT p.sku, p.name, l.quantity, l.refund_amount unit_amount,
                       CASE WHEN l.restock THEN 'Restocked' ELSE 'Not restocked' END note
                FROM customer_return_lines l JOIN products p ON p.id=l.product_id
                WHERE l.customer_return_id=? ORDER BY l.id""", returnId);
    }

    // -------------------------------------------------------- supplier returns

    private static final String SUPPLIER_RETURN_SELECT = """
            SELECT r.id, r.return_number, r.purchase_order_id, o.order_number, s.name supplier_name,
                   r.warehouse_id, w.name warehouse_name, r.status, r.reason, u.username, r.created_at, r.dispatched_at,
                   COALESCE(x.units, 0) units
            FROM supplier_returns r
            JOIN purchase_orders o ON o.id=r.purchase_order_id
            JOIN suppliers s ON s.id=r.supplier_id
            JOIN warehouses w ON w.id=r.warehouse_id
            JOIN users u ON u.id=r.created_by
            LEFT JOIN (SELECT supplier_return_id, SUM(quantity) units FROM supplier_return_lines
                       GROUP BY supplier_return_id) x ON x.supplier_return_id=r.id
            """;

    private static SupplierReturn mapSupplierReturn(ResultSet r) throws SQLException {
        return new SupplierReturn(r.getLong("id"), r.getString("return_number"), r.getLong("purchase_order_id"),
                r.getString("order_number"), r.getString("supplier_name"), r.getLong("warehouse_id"),
                r.getString("warehouse_name"), SupplierReturnStatus.valueOf(r.getString("status")), r.getString("reason"), r.getString("username"),
                dateTime(r, "created_at"), dateTime(r, "dispatched_at"), r.getInt("units"));
    }

    @Override
    public DocumentId insertSupplierReturn(Connection c, long orderId, long supplierId, long warehouseId, String reason,
                                           long userId) throws SQLException {
        long id = insert(c, """
                INSERT INTO supplier_returns (purchase_order_id, supplier_id, warehouse_id, status, reason, created_by)
                VALUES (?, ?, ?, 'PENDING', ?, ?)""", orderId, supplierId, warehouseId, reason, userId);
        return new DocumentId(id, assignNumber(c, "supplier_returns", "return_number", id, "SR"));
    }

    @Override
    public void insertSupplierReturnLine(Connection c, long returnId, long orderLineId, long productId, int quantity,
                                         BigDecimal unitCost) throws SQLException {
        insert(c, """
                INSERT INTO supplier_return_lines (supplier_return_id, purchase_order_line_id, product_id, quantity, unit_cost)
                VALUES (?, ?, ?, ?, ?)""", returnId, orderLineId, productId, quantity, unitCost);
    }

    @Override
    public Optional<SupplierReturnStatus> lockSupplierReturn(Connection c, long returnId) throws SQLException {
        return query(c, "SELECT status FROM supplier_returns WHERE id=? FOR UPDATE", List.of(returnId),
                r -> SupplierReturnStatus.valueOf(r.getString(1))).stream().findFirst();
    }

    @Override
    public Optional<SupplierReturn> supplierReturn(Connection c, long returnId) throws SQLException {
        return query(c, SUPPLIER_RETURN_SELECT + " WHERE r.id=?", List.of(returnId),
                JdbcOperationsRepository::mapSupplierReturn).stream().findFirst();
    }

    @Override
    public List<ReturnStockLine> supplierReturnStockLines(Connection c, long returnId) throws SQLException {
        return query(c, "SELECT product_id, quantity FROM supplier_return_lines WHERE supplier_return_id=? ORDER BY id",
                List.of(returnId), r -> new ReturnStockLine(r.getLong("product_id"), r.getInt("quantity")));
    }

    @Override
    public void setSupplierReturnStatus(Connection c, long returnId, SupplierReturnStatus status, long userId)
            throws SQLException {
        if (status == SupplierReturnStatus.DISPATCHED) {
            update(c, "UPDATE supplier_returns SET status=?, dispatched_by=?, dispatched_at=NOW() WHERE id=?",
                    status.name(), userId, returnId);
        } else {
            update(c, "UPDATE supplier_returns SET status=? WHERE id=?", status.name(), returnId);
        }
    }

    @Override
    public List<SupplierReturn> supplierReturns(Connection c, String search) throws SQLException {
        return query(c, SUPPLIER_RETURN_SELECT + """
                WHERE (r.return_number LIKE ? OR o.order_number LIKE ? OR s.name LIKE ?)
                ORDER BY r.id DESC LIMIT 500""", List.of(like(search), like(search), like(search)),
                JdbcOperationsRepository::mapSupplierReturn);
    }

    @Override
    public List<DocumentLine> supplierReturnLines(Connection c, long returnId) throws SQLException {
        return documentLines(c, """
                SELECT p.sku, p.name, l.quantity, l.unit_cost unit_amount, NULL note FROM supplier_return_lines l
                JOIN products p ON p.id=l.product_id WHERE l.supplier_return_id=? ORDER BY l.id""", returnId);
    }

    // -------------------------------------------------------------- stocktakes

    @Override
    public void lockWarehouse(Connection c, long warehouseId) throws SQLException {
        if (query(c, "SELECT id FROM warehouses WHERE id=? FOR UPDATE", List.of(warehouseId), r -> r.getLong(1)).isEmpty()) {
            throw new SQLException("The warehouse no longer exists.");
        }
    }

    @Override
    public boolean hasOpenStocktake(Connection c, long warehouseId) throws SQLException {
        return !query(c, "SELECT id FROM stocktakes WHERE warehouse_id=? AND status='IN_PROGRESS'",
                List.of(warehouseId), r -> r.getLong(1)).isEmpty();
    }

    @Override
    public DocumentId insertStocktake(Connection c, long warehouseId, String notes, long userId) throws SQLException {
        long id = insert(c, "INSERT INTO stocktakes (warehouse_id, status, notes, started_by) VALUES (?, 'IN_PROGRESS', ?, ?)",
                warehouseId, notes, userId);
        return new DocumentId(id, assignNumber(c, "stocktakes", "stocktake_number", id, "ST"));
    }

    @Override
    public int snapshotLines(Connection c, long stocktakeId, long warehouseId) throws SQLException {
        return update(c, """
                INSERT INTO stocktake_lines (stocktake_id, product_id, expected_quantity)
                SELECT ?, p.id, COALESCE(s.quantity, 0)
                FROM products p
                LEFT JOIN stock_levels s ON s.product_id=p.id AND s.warehouse_id=?
                WHERE p.active=TRUE OR COALESCE(s.quantity, 0) > 0""", stocktakeId, warehouseId);
    }

    @Override
    public Optional<StocktakeStatus> lockStocktake(Connection c, long stocktakeId) throws SQLException {
        return query(c, "SELECT status FROM stocktakes WHERE id=? FOR UPDATE", List.of(stocktakeId),
                r -> StocktakeStatus.valueOf(r.getString(1))).stream().findFirst();
    }

    private static final String STOCKTAKE_SELECT = """
            SELECT t.id, t.stocktake_number, t.warehouse_id, w.name warehouse_name, t.status, t.notes, u.username,
                   t.started_at, t.finalized_at, COALESCE(x.line_count, 0) line_count,
                   COALESCE(x.counted, 0) counted, COALESCE(x.adjusted, 0) adjusted
            FROM stocktakes t
            JOIN warehouses w ON w.id=t.warehouse_id
            JOIN users u ON u.id=t.started_by
            LEFT JOIN (SELECT stocktake_id, COUNT(*) line_count, COUNT(counted_quantity) counted,
                              SUM(CASE WHEN adjustment_quantity IS NOT NULL AND adjustment_quantity <> 0 THEN 1 ELSE 0 END) adjusted
                       FROM stocktake_lines GROUP BY stocktake_id) x ON x.stocktake_id=t.id
            """;

    private static Stocktake mapStocktake(ResultSet r) throws SQLException {
        return new Stocktake(r.getLong("id"), r.getString("stocktake_number"), r.getLong("warehouse_id"),
                r.getString("warehouse_name"), StocktakeStatus.valueOf(r.getString("status")), r.getString("notes"),
                r.getString("username"), dateTime(r, "started_at"), dateTime(r, "finalized_at"),
                r.getInt("line_count"), r.getInt("counted"), r.getInt("adjusted"));
    }

    @Override
    public Optional<Stocktake> stocktake(Connection c, long stocktakeId) throws SQLException {
        return query(c, STOCKTAKE_SELECT + " WHERE t.id=?", List.of(stocktakeId), JdbcOperationsRepository::mapStocktake)
                .stream().findFirst();
    }

    @Override
    public List<Stocktake> stocktakes(Connection c, String search) throws SQLException {
        return query(c, STOCKTAKE_SELECT + " WHERE (t.stocktake_number LIKE ? OR w.name LIKE ?) ORDER BY t.id DESC LIMIT 500",
                List.of(like(search), like(search)), JdbcOperationsRepository::mapStocktake);
    }

    @Override
    public List<StocktakeLine> stocktakeLines(Connection c, long stocktakeId) throws SQLException {
        return query(c, """
                SELECT l.id, l.product_id, p.sku, p.name, l.expected_quantity, l.counted_quantity,
                       l.final_system_quantity, l.adjustment_quantity
                FROM stocktake_lines l JOIN products p ON p.id=l.product_id
                WHERE l.stocktake_id=? ORDER BY p.name""", List.of(stocktakeId),
                r -> new StocktakeLine(r.getLong("id"), r.getLong("product_id"), r.getString("sku"), r.getString("name"),
                        r.getInt("expected_quantity"), nullableInt(r, "counted_quantity"),
                        nullableInt(r, "final_system_quantity"), nullableInt(r, "adjustment_quantity")));
    }

    @Override
    public void updateCount(Connection c, long stocktakeId, long lineId, Integer countedQuantity) throws SQLException {
        if (update(c, "UPDATE stocktake_lines SET counted_quantity=? WHERE id=? AND stocktake_id=?",
                countedQuantity, lineId, stocktakeId) != 1) {
            throw new SQLException("A counted line does not belong to this stocktake.", "23000");
        }
    }

    @Override
    public void recordAdjustment(Connection c, long lineId, int finalSystemQuantity, int adjustment) throws SQLException {
        update(c, "UPDATE stocktake_lines SET final_system_quantity=?, adjustment_quantity=? WHERE id=?",
                finalSystemQuantity, adjustment, lineId);
    }

    @Override
    public void setStocktakeStatus(Connection c, long stocktakeId, StocktakeStatus status, long userId)
            throws SQLException {
        if (status == StocktakeStatus.FINALIZED) {
            update(c, "UPDATE stocktakes SET status=?, finalized_by=?, finalized_at=NOW() WHERE id=?",
                    status.name(), userId, stocktakeId);
        } else {
            update(c, "UPDATE stocktakes SET status=? WHERE id=?", status.name(), stocktakeId);
        }
    }
}
