package com.stockpilot.repository;

import com.stockpilot.report.ReportPeriod;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static com.stockpilot.repository.JdbcSupport.*;

public class JdbcReportRepository implements ReportRepository {

    @Override
    public List<SalesLine> salesByProduct(Connection c, ReportPeriod period) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT p.sku, p.name, SUM(sl.quantity) AS units, SUM(sl.line_total) AS revenue,
                       SUM(sl.quantity * sl.unit_cost) AS cost
                FROM sale_lines sl
                JOIN sales s ON s.id = sl.sale_id
                JOIN products p ON p.id = sl.product_id
                WHERE s.sold_at >= ? AND s.sold_at < ?
                GROUP BY p.id, p.sku, p.name
                ORDER BY revenue DESC, p.sku""")) {
            bind(s, List.of(period.startInclusive(), period.endExclusive()));
            try (ResultSet r = s.executeQuery()) {
                List<SalesLine> lines = new ArrayList<>();
                while (r.next()) {
                    lines.add(new SalesLine(r.getString("sku"), r.getString("name"), r.getLong("units"),
                            money(r, "revenue"), money(r, "cost")));
                }
                return lines;
            }
        }
    }

    @Override
    public SalesTotals salesTotals(Connection c, ReportPeriod period) throws SQLException {
        List<Object> range = List.of(period.startInclusive(), period.endExclusive());
        long count;
        BigDecimal revenue;
        try (PreparedStatement s = c.prepareStatement(
                "SELECT COUNT(*) AS n, COALESCE(SUM(total_amount), 0) AS total FROM sales "
                        + "WHERE sold_at >= ? AND sold_at < ?")) {
            bind(s, range);
            try (ResultSet r = s.executeQuery()) {
                r.next();
                count = r.getLong("n");
                revenue = money(r, "total");
            }
        }
        BigDecimal cost = scalar(c, """
                SELECT COALESCE(SUM(sl.quantity * sl.unit_cost), 0)
                FROM sale_lines sl JOIN sales s ON s.id = sl.sale_id
                WHERE s.sold_at >= ? AND s.sold_at < ?""", range);
        BigDecimal refunds = scalar(c, """
                SELECT COALESCE(SUM(refund_amount), 0) FROM customer_returns
                WHERE created_at >= ? AND created_at < ?""", range);
        BigDecimal restockedCost = scalar(c, """
                SELECT COALESCE(SUM(crl.quantity * sl.unit_cost), 0)
                FROM customer_return_lines crl
                JOIN customer_returns cr ON cr.id = crl.customer_return_id
                JOIN sale_lines sl ON sl.id = crl.sale_line_id
                WHERE crl.restock = TRUE AND cr.created_at >= ? AND cr.created_at < ?""", range);
        return new SalesTotals(count, revenue, refunds, cost, restockedCost);
    }

    @Override
    public List<SupplierPurchase> purchasesBySupplier(Connection c, ReportPeriod period) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT su.name AS supplier, COUNT(DISTINCT gr.id) AS receipts, SUM(grl.quantity) AS units,
                       SUM(grl.quantity * grl.unit_cost) AS total_value
                FROM goods_receipt_lines grl
                JOIN goods_receipts gr ON gr.id = grl.goods_receipt_id
                JOIN purchase_orders po ON po.id = gr.purchase_order_id
                JOIN suppliers su ON su.id = po.supplier_id
                WHERE gr.received_at >= ? AND gr.received_at < ?
                GROUP BY su.id, su.name
                ORDER BY total_value DESC, su.name""")) {
            bind(s, List.of(period.startInclusive(), period.endExclusive()));
            try (ResultSet r = s.executeQuery()) {
                List<SupplierPurchase> purchases = new ArrayList<>();
                while (r.next()) {
                    purchases.add(new SupplierPurchase(r.getString("supplier"), r.getLong("receipts"),
                            r.getLong("units"), money(r, "total_value")));
                }
                return purchases;
            }
        }
    }

    @Override
    public PurchaseTotals purchaseTotals(Connection c, ReportPeriod period) throws SQLException {
        List<Object> range = List.of(period.startInclusive(), period.endExclusive());
        BigDecimal returns = scalar(c, """
                SELECT COALESCE(SUM(srl.quantity * srl.unit_cost), 0)
                FROM supplier_return_lines srl JOIN supplier_returns sr ON sr.id = srl.supplier_return_id
                WHERE sr.status = 'DISPATCHED' AND sr.dispatched_at >= ? AND sr.dispatched_at < ?""", range);
        try (PreparedStatement s = c.prepareStatement(
                "SELECT COUNT(*) AS n, COALESCE(SUM(amount), 0) AS total FROM supplier_invoices "
                        + "WHERE invoice_date >= ? AND invoice_date < ?")) {
            bind(s, range);
            try (ResultSet r = s.executeQuery()) {
                r.next();
                return new PurchaseTotals(returns, r.getLong("n"), money(r, "total"));
            }
        }
    }

    @Override
    public List<StockValueLine> stockValuation(Connection c) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                SELECT p.sku, p.name, w.code, sl.quantity, sl.average_cost,
                       sl.quantity * sl.average_cost AS stock_value
                FROM stock_levels sl
                JOIN products p ON p.id = sl.product_id
                JOIN warehouses w ON w.id = sl.warehouse_id
                WHERE sl.quantity > 0
                ORDER BY stock_value DESC, p.sku, w.code""");
             ResultSet r = s.executeQuery()) {
            List<StockValueLine> lines = new ArrayList<>();
            while (r.next()) {
                lines.add(new StockValueLine(r.getString("sku"), r.getString("name"), r.getString("code"),
                        r.getLong("quantity"), money(r, "average_cost"), money(r, "stock_value")));
            }
            return lines;
        }
    }

    private static BigDecimal scalar(Connection c, String sql, List<Object> values) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(sql)) {
            bind(s, values);
            try (ResultSet r = s.executeQuery()) {
                r.next();
                return moneyAt(r, 1);
            }
        }
    }

    private static BigDecimal moneyAt(ResultSet results, int column) throws SQLException {
        BigDecimal value = results.getBigDecimal(column);
        return value == null ? BigDecimal.ZERO : value;
    }
}
