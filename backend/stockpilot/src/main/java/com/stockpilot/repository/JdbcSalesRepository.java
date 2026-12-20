package com.stockpilot.repository;

import com.stockpilot.model.Customer;
import com.stockpilot.model.Sale;
import com.stockpilot.model.SaleLine;
import com.stockpilot.model.SaleableProduct;
import com.stockpilot.model.SalesInvoice;
import com.stockpilot.service.CustomerInput;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.stockpilot.repository.JdbcSupport.*;

public class JdbcSalesRepository implements SalesRepository {
    private static final String SALE_SELECT = """
            SELECT s.id, s.sale_number, i.invoice_number, s.warehouse_id, w.name warehouse_name, s.customer_id,
                   c.name customer_name, s.total_amount, u.username, s.sold_at
            FROM sales s
            JOIN warehouses w ON w.id=s.warehouse_id
            LEFT JOIN customers c ON c.id=s.customer_id
            LEFT JOIN sales_invoices i ON i.sale_id=s.id
            JOIN users u ON u.id=s.sold_by
            """;

    @Override
    public List<Customer> customers(Connection c, String search, boolean includeInactive) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT id, name, email, phone, address, active FROM customers
                WHERE (? OR active=TRUE) AND (name LIKE ? OR COALESCE(email, '') LIKE ? OR COALESCE(phone, '') LIKE ?)
                ORDER BY name""")) {
            bind(s, List.of(includeInactive, like(search), like(search), like(search)));
            try (ResultSet r = s.executeQuery()) {
                List<Customer> customers = new ArrayList<>();
                while (r.next()) {
                    customers.add(new Customer(r.getLong("id"), r.getString("name"), r.getString("email"),
                            r.getString("phone"), r.getString("address"), r.getBoolean("active")));
                }
                return customers;
            }
        }
    }

    @Override
    public long saveCustomer(Connection c, Long id, CustomerInput input) throws SQLException {
        if (id == null) {
            return insert(c, "INSERT INTO customers (name, email, phone, address) VALUES (?, ?, ?, ?)",
                    input.name(), input.email(), input.phone(), input.address());
        }
        if (update(c, "UPDATE customers SET name=?, email=?, phone=?, address=? WHERE id=?",
                input.name(), input.email(), input.phone(), input.address(), id) != 1) {
            throw new SQLException("The customer no longer exists.");
        }
        return id;
    }

    @Override
    public void setCustomerActive(Connection c, long id, boolean active) throws SQLException {
        if (update(c, "UPDATE customers SET active=? WHERE id=?", active, id) != 1) {
            throw new SQLException("The customer no longer exists.");
        }
    }

    @Override
    public List<SaleableProduct> saleableProducts(Connection c, long warehouseId, String search) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT p.id, p.sku, p.name, p.sale_price, COALESCE(l.quantity, 0) available
                FROM products p
                LEFT JOIN stock_levels l ON l.product_id=p.id AND l.warehouse_id=?
                WHERE p.active=TRUE AND (p.sku LIKE ? OR p.name LIKE ? OR COALESCE(p.barcode, '') LIKE ?)
                ORDER BY p.name LIMIT 500""")) {
            bind(s, List.of(warehouseId, like(search), like(search), like(search)));
            try (ResultSet r = s.executeQuery()) {
                List<SaleableProduct> products = new ArrayList<>();
                while (r.next()) {
                    products.add(new SaleableProduct(r.getLong("id"), r.getString("sku"), r.getString("name"),
                            r.getBigDecimal("sale_price"), r.getInt("available")));
                }
                return products;
            }
        }
    }

    @Override
    public Map<Long, ProductPrice> productPrices(Connection c, Collection<Long> productIds) throws SQLException {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(productIds.size(), "?"));
        try (PreparedStatement s = c.prepareStatement(
                "SELECT id, sku, name, sale_price, active FROM products WHERE id IN (" + placeholders + ")")) {
            bind(s, new ArrayList<>(productIds));
            try (ResultSet r = s.executeQuery()) {
                Map<Long, ProductPrice> prices = new HashMap<>();
                while (r.next()) {
                    prices.put(r.getLong("id"), new ProductPrice(r.getString("sku"), r.getString("name"),
                            r.getBigDecimal("sale_price"), r.getBoolean("active")));
                }
                return prices;
            }
        }
    }

    @Override
    public DocumentId insertSale(Connection c, long warehouseId, Long customerId, BigDecimal total, long userId)
            throws SQLException {
        long id = insert(c, "INSERT INTO sales (warehouse_id, customer_id, total_amount, sold_by) VALUES (?, ?, ?, ?)",
                warehouseId, customerId, total, userId);
        return new DocumentId(id, assignNumber(c, "sales", "sale_number", id, "SO"));
    }

    @Override
    public long insertSaleLine(Connection c, long saleId, long productId, int quantity, BigDecimal unitPrice,
                               BigDecimal unitCost, BigDecimal lineTotal) throws SQLException {
        return insert(c, """
                INSERT INTO sale_lines (sale_id, product_id, quantity, unit_price, unit_cost, line_total)
                VALUES (?, ?, ?, ?, ?, ?)""", saleId, productId, quantity, unitPrice, unitCost, lineTotal);
    }

    @Override
    public DocumentId insertInvoice(Connection c, long saleId, BigDecimal total) throws SQLException {
        long id = insert(c, "INSERT INTO sales_invoices (sale_id, total_amount) VALUES (?, ?)", saleId, total);
        return new DocumentId(id, assignNumber(c, "sales_invoices", "invoice_number", id, "INV"));
    }

    @Override
    public boolean lockSale(Connection c, long saleId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("SELECT id FROM sales WHERE id=? FOR UPDATE")) {
            s.setLong(1, saleId);
            try (ResultSet r = s.executeQuery()) {
                return r.next();
            }
        }
    }

    @Override
    public Optional<Sale> sale(Connection c, long saleId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(SALE_SELECT + " WHERE s.id=?")) {
            s.setLong(1, saleId);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(mapSale(r)) : Optional.empty();
            }
        }
    }

    @Override
    public List<Sale> sales(Connection c, String search) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(SALE_SELECT + """
                WHERE (s.sale_number LIKE ? OR COALESCE(i.invoice_number, '') LIKE ? OR COALESCE(c.name, '') LIKE ?)
                ORDER BY s.id DESC LIMIT 500""")) {
            bind(s, List.of(like(search), like(search), like(search)));
            try (ResultSet r = s.executeQuery()) {
                List<Sale> sales = new ArrayList<>();
                while (r.next()) {
                    sales.add(mapSale(r));
                }
                return sales;
            }
        }
    }

    private static Sale mapSale(ResultSet r) throws SQLException {
        return new Sale(r.getLong("id"), r.getString("sale_number"), r.getString("invoice_number"),
                r.getLong("warehouse_id"), r.getString("warehouse_name"), nullableLong(r, "customer_id"),
                r.getString("customer_name"), r.getBigDecimal("total_amount"), r.getString("username"),
                dateTime(r, "sold_at"));
    }

    @Override
    public List<SaleLine> saleLines(Connection c, long saleId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT l.id, l.sale_id, l.product_id, p.sku, p.name, l.quantity, l.unit_price, l.unit_cost, l.line_total,
                       COALESCE((SELECT SUM(rl.quantity) FROM customer_return_lines rl WHERE rl.sale_line_id=l.id), 0) returned
                FROM sale_lines l JOIN products p ON p.id=l.product_id
                WHERE l.sale_id=? ORDER BY l.id""")) {
            s.setLong(1, saleId);
            try (ResultSet r = s.executeQuery()) {
                List<SaleLine> lines = new ArrayList<>();
                while (r.next()) {
                    lines.add(new SaleLine(r.getLong("id"), r.getLong("sale_id"), r.getLong("product_id"),
                            r.getString("sku"), r.getString("name"), r.getInt("quantity"), r.getInt("returned"),
                            r.getBigDecimal("unit_price"), r.getBigDecimal("unit_cost"), r.getBigDecimal("line_total")));
                }
                return lines;
            }
        }
    }

    @Override
    public List<SalesInvoice> invoices(Connection c, String search) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT i.id, i.invoice_number, i.sale_id, s.sale_number, c.name customer_name, w.name warehouse_name,
                       i.total_amount, i.issued_at, u.username
                FROM sales_invoices i
                JOIN sales s ON s.id=i.sale_id
                JOIN warehouses w ON w.id=s.warehouse_id
                LEFT JOIN customers c ON c.id=s.customer_id
                JOIN users u ON u.id=s.sold_by
                WHERE (i.invoice_number LIKE ? OR s.sale_number LIKE ? OR COALESCE(c.name, '') LIKE ?)
                ORDER BY i.id DESC LIMIT 500""")) {
            bind(s, List.of(like(search), like(search), like(search)));
            try (ResultSet r = s.executeQuery()) {
                List<SalesInvoice> invoices = new ArrayList<>();
                while (r.next()) {
                    invoices.add(new SalesInvoice(r.getLong("id"), r.getString("invoice_number"), r.getLong("sale_id"),
                            r.getString("sale_number"), r.getString("customer_name"), r.getString("warehouse_name"),
                            r.getBigDecimal("total_amount"), dateTime(r, "issued_at"), r.getString("username")));
                }
                return invoices;
            }
        }
    }
}
