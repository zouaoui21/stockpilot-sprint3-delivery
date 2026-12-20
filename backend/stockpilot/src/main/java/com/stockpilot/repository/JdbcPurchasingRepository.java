package com.stockpilot.repository;

import com.stockpilot.model.DocumentLine;
import com.stockpilot.model.GoodsReceipt;
import com.stockpilot.model.PurchaseOrder;
import com.stockpilot.model.PurchaseOrderLine;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.model.SupplierInvoice;
import com.stockpilot.service.PurchaseOrderInput;
import com.stockpilot.service.PurchaseOrderLineInput;
import com.stockpilot.service.SupplierInvoiceInput;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.stockpilot.repository.JdbcSupport.*;

public class JdbcPurchasingRepository implements PurchasingRepository {
    private static final String ORDER_SELECT = """
            SELECT o.id, o.order_number, o.supplier_id, s.name supplier_name, o.warehouse_id, w.name warehouse_name,
                   o.status, o.order_date, o.expected_date, o.notes, u.username created_by,
                   COALESCE(t.total, 0) total, COALESCE(t.ordered, 0) ordered_units,
                   COALESCE(t.received, 0) received_units
            FROM purchase_orders o
            JOIN suppliers s ON s.id=o.supplier_id
            JOIN warehouses w ON w.id=o.warehouse_id
            JOIN users u ON u.id=o.created_by
            LEFT JOIN (SELECT purchase_order_id, SUM(ordered_quantity * unit_cost) total,
                              SUM(ordered_quantity) ordered, SUM(received_quantity) received
                       FROM purchase_order_lines GROUP BY purchase_order_id) t ON t.purchase_order_id=o.id
            """;

    @Override
    public DocumentId insertOrder(Connection c, PurchaseOrderInput input, LocalDate orderDate, long userId)
            throws SQLException {
        long id = insert(c, """
                INSERT INTO purchase_orders (supplier_id, warehouse_id, status, order_date, expected_date, notes, created_by)
                VALUES (?, ?, 'DRAFT', ?, ?, ?, ?)""",
                input.supplierId(), input.warehouseId(), java.sql.Date.valueOf(orderDate),
                input.expectedDate() == null ? null : java.sql.Date.valueOf(input.expectedDate()), input.notes(), userId);
        return new DocumentId(id, assignNumber(c, "purchase_orders", "order_number", id, "PO"));
    }

    @Override
    public void updateOrderHeader(Connection c, long orderId, PurchaseOrderInput input) throws SQLException {
        update(c, "UPDATE purchase_orders SET supplier_id=?, warehouse_id=?, expected_date=?, notes=? WHERE id=?",
                input.supplierId(), input.warehouseId(),
                input.expectedDate() == null ? null : java.sql.Date.valueOf(input.expectedDate()), input.notes(), orderId);
    }

    @Override
    public void replaceLines(Connection c, long orderId, PurchaseOrderInput input) throws SQLException {
        update(c, "DELETE FROM purchase_order_lines WHERE purchase_order_id=?", orderId);
        for (PurchaseOrderLineInput line : input.lines()) {
            insert(c, "INSERT INTO purchase_order_lines (purchase_order_id, product_id, ordered_quantity, unit_cost) VALUES (?, ?, ?, ?)",
                    orderId, line.productId(), line.quantity(), line.unitCost());
        }
    }

    @Override
    public Optional<PurchaseOrderStatus> lockOrder(Connection c, long orderId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("SELECT status FROM purchase_orders WHERE id=? FOR UPDATE")) {
            s.setLong(1, orderId);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(PurchaseOrderStatus.valueOf(r.getString(1))) : Optional.empty();
            }
        }
    }

    @Override
    public Optional<PurchaseOrder> order(Connection c, long orderId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(ORDER_SELECT + " WHERE o.id=?")) {
            s.setLong(1, orderId);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(mapOrder(r)) : Optional.empty();
            }
        }
    }

    @Override
    public List<PurchaseOrder> orders(Connection c, String search, PurchaseOrderStatus status) throws SQLException {
        List<Object> params = new ArrayList<>(List.of(like(search), like(search), like(search)));
        String sql = ORDER_SELECT + " WHERE (o.order_number LIKE ? OR s.name LIKE ? OR w.name LIKE ?)";
        if (status != null) {
            sql += " AND o.status=?";
            params.add(status.name());
        }
        sql += " ORDER BY o.id DESC LIMIT 500";
        try (PreparedStatement s = c.prepareStatement(sql)) {
            bind(s, params);
            try (ResultSet r = s.executeQuery()) {
                List<PurchaseOrder> orders = new ArrayList<>();
                while (r.next()) {
                    orders.add(mapOrder(r));
                }
                return orders;
            }
        }
    }

    private static PurchaseOrder mapOrder(ResultSet r) throws SQLException {
        return new PurchaseOrder(r.getLong("id"), r.getString("order_number"), r.getLong("supplier_id"),
                r.getString("supplier_name"), r.getLong("warehouse_id"), r.getString("warehouse_name"),
                PurchaseOrderStatus.valueOf(r.getString("status")), date(r, "order_date"), date(r, "expected_date"),
                r.getString("notes"), r.getString("created_by"), money(r, "total"), r.getInt("ordered_units"),
                r.getInt("received_units"));
    }

    @Override
    public List<PurchaseOrderLine> lines(Connection c, long orderId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT l.id, l.purchase_order_id, l.product_id, p.sku, p.name, l.ordered_quantity, l.received_quantity,
                       l.unit_cost,
                       COALESCE((SELECT SUM(rl.quantity) FROM supplier_return_lines rl
                                 JOIN supplier_returns sr ON sr.id=rl.supplier_return_id
                                 WHERE rl.purchase_order_line_id=l.id AND sr.status<>'CANCELLED'), 0) returned_quantity
                FROM purchase_order_lines l
                JOIN products p ON p.id=l.product_id
                WHERE l.purchase_order_id=?
                ORDER BY l.id""")) {
            s.setLong(1, orderId);
            try (ResultSet r = s.executeQuery()) {
                List<PurchaseOrderLine> lines = new ArrayList<>();
                while (r.next()) {
                    lines.add(new PurchaseOrderLine(r.getLong("id"), r.getLong("purchase_order_id"),
                            r.getLong("product_id"), r.getString("sku"), r.getString("name"),
                            r.getInt("ordered_quantity"), r.getInt("received_quantity"),
                            r.getInt("returned_quantity"), r.getBigDecimal("unit_cost")));
                }
                return lines;
            }
        }
    }

    @Override
    public void updateStatus(Connection c, long orderId, PurchaseOrderStatus status, long userId, String reason)
            throws SQLException {
        switch (status) {
            case SUBMITTED -> update(c, "UPDATE purchase_orders SET status=?, submitted_at=NOW() WHERE id=?",
                    status.name(), orderId);
            case DRAFT -> update(c, "UPDATE purchase_orders SET status=?, submitted_at=NULL WHERE id=?",
                    status.name(), orderId);
            case APPROVED -> update(c, "UPDATE purchase_orders SET status=?, approved_by=?, approved_at=NOW() WHERE id=?",
                    status.name(), userId, orderId);
            case CANCELLED -> update(c, """
                    UPDATE purchase_orders SET status=?, cancelled_by=?, cancelled_at=NOW(), cancel_reason=? WHERE id=?""",
                    status.name(), userId, reason, orderId);
            default -> update(c, "UPDATE purchase_orders SET status=? WHERE id=?", status.name(), orderId);
        }
    }

    @Override
    public DocumentId insertReceipt(Connection c, long orderId, long warehouseId, String notes, long userId)
            throws SQLException {
        long id = insert(c, "INSERT INTO goods_receipts (purchase_order_id, warehouse_id, notes, received_by) VALUES (?, ?, ?, ?)",
                orderId, warehouseId, notes, userId);
        return new DocumentId(id, assignNumber(c, "goods_receipts", "receipt_number", id, "GR"));
    }

    @Override
    public void insertReceiptLine(Connection c, long receiptId, long orderLineId, long productId, int quantity,
                                  BigDecimal unitCost) throws SQLException {
        insert(c, """
                INSERT INTO goods_receipt_lines (goods_receipt_id, purchase_order_line_id, product_id, quantity, unit_cost)
                VALUES (?, ?, ?, ?, ?)""", receiptId, orderLineId, productId, quantity, unitCost);
    }

    @Override
    public void addReceivedQuantity(Connection c, long orderLineId, int quantity) throws SQLException {
        int rows = update(c, """
                UPDATE purchase_order_lines SET received_quantity=received_quantity + ?
                WHERE id=? AND received_quantity + ? <= ordered_quantity""", quantity, orderLineId, quantity);
        if (rows != 1) {
            throw new SQLException("The received quantity would exceed the ordered quantity.", "23000");
        }
    }

    @Override
    public List<GoodsReceipt> receipts(Connection c, String search, Long orderId) throws SQLException {
        List<Object> params = new ArrayList<>(List.of(like(search), like(search), like(search)));
        String sql = """
                SELECT g.id, g.receipt_number, g.purchase_order_id, o.order_number, s.name supplier_name,
                       w.name warehouse_name, u.username, g.received_at, g.notes,
                       COALESCE(t.units, 0) units, COALESCE(t.cost, 0) cost
                FROM goods_receipts g
                JOIN purchase_orders o ON o.id=g.purchase_order_id
                JOIN suppliers s ON s.id=o.supplier_id
                JOIN warehouses w ON w.id=g.warehouse_id
                JOIN users u ON u.id=g.received_by
                LEFT JOIN (SELECT goods_receipt_id, SUM(quantity) units, SUM(quantity * unit_cost) cost
                           FROM goods_receipt_lines GROUP BY goods_receipt_id) t ON t.goods_receipt_id=g.id
                WHERE (g.receipt_number LIKE ? OR o.order_number LIKE ? OR s.name LIKE ?)
                """;
        if (orderId != null) {
            sql += " AND g.purchase_order_id=?";
            params.add(orderId);
        }
        sql += " ORDER BY g.id DESC LIMIT 500";
        try (PreparedStatement s = c.prepareStatement(sql)) {
            bind(s, params);
            try (ResultSet r = s.executeQuery()) {
                List<GoodsReceipt> receipts = new ArrayList<>();
                while (r.next()) {
                    receipts.add(new GoodsReceipt(r.getLong("id"), r.getString("receipt_number"),
                            r.getLong("purchase_order_id"), r.getString("order_number"), r.getString("supplier_name"),
                            r.getString("warehouse_name"), r.getString("username"), dateTime(r, "received_at"),
                            r.getInt("units"), money(r, "cost"), r.getString("notes")));
                }
                return receipts;
            }
        }
    }

    @Override
    public List<DocumentLine> receiptLines(Connection c, long receiptId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT p.sku, p.name, l.quantity, l.unit_cost FROM goods_receipt_lines l
                JOIN products p ON p.id=l.product_id WHERE l.goods_receipt_id=? ORDER BY l.id""")) {
            s.setLong(1, receiptId);
            try (ResultSet r = s.executeQuery()) {
                List<DocumentLine> lines = new ArrayList<>();
                while (r.next()) {
                    lines.add(new DocumentLine(r.getString("sku"), r.getString("name"), r.getInt("quantity"),
                            r.getBigDecimal("unit_cost"), null));
                }
                return lines;
            }
        }
    }

    @Override
    public long insertSupplierInvoice(Connection c, SupplierInvoiceInput input, long userId) throws SQLException {
        return insert(c, """
                INSERT INTO supplier_invoices (supplier_id, purchase_order_id, invoice_reference, invoice_date, amount, recorded_by)
                VALUES (?, ?, ?, ?, ?, ?)""", input.supplierId(), input.orderId(), input.reference(),
                java.sql.Date.valueOf(input.invoiceDate()), input.amount(), userId);
    }

    @Override
    public List<SupplierInvoice> supplierInvoices(Connection c, String search, Long orderId) throws SQLException {
        List<Object> params = new ArrayList<>(List.of(like(search), like(search), like(search)));
        String sql = """
                SELECT i.id, i.supplier_id, s.name supplier_name, i.purchase_order_id, o.order_number,
                       i.invoice_reference, i.invoice_date, i.amount, u.username, i.recorded_at
                FROM supplier_invoices i
                JOIN suppliers s ON s.id=i.supplier_id
                LEFT JOIN purchase_orders o ON o.id=i.purchase_order_id
                JOIN users u ON u.id=i.recorded_by
                WHERE (i.invoice_reference LIKE ? OR s.name LIKE ? OR COALESCE(o.order_number, '') LIKE ?)
                """;
        if (orderId != null) {
            sql += " AND i.purchase_order_id=?";
            params.add(orderId);
        }
        sql += " ORDER BY i.invoice_date DESC, i.id DESC LIMIT 500";
        try (PreparedStatement s = c.prepareStatement(sql)) {
            bind(s, params);
            try (ResultSet r = s.executeQuery()) {
                List<SupplierInvoice> invoices = new ArrayList<>();
                while (r.next()) {
                    invoices.add(new SupplierInvoice(r.getLong("id"), r.getLong("supplier_id"),
                            r.getString("supplier_name"), nullableLong(r, "purchase_order_id"),
                            r.getString("order_number"), r.getString("invoice_reference"), date(r, "invoice_date"),
                            r.getBigDecimal("amount"), r.getString("username"), dateTime(r, "recorded_at")));
                }
                return invoices;
            }
        }
    }
}
