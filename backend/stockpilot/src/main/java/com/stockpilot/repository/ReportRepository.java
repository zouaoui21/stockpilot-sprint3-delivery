package com.stockpilot.repository;

import com.stockpilot.report.ReportPeriod;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Read-only aggregate queries behind the reports. Every amount comes from values frozen at transaction time. */
public interface ReportRepository {
    record SalesLine(String sku, String productName, long quantity, BigDecimal revenue, BigDecimal cost) {
    }

    /**
     * Sales figures for a period. Refunds and restocked-return costs are attributed to the period in which the
     * return was recorded, not to the period of the original sale.
     */
    record SalesTotals(long salesCount, BigDecimal revenue, BigDecimal refunds, BigDecimal costOfGoodsSold,
                       BigDecimal restockedReturnCost) {
    }

    record SupplierPurchase(String supplier, long receipts, long quantity, BigDecimal value) {
    }

    record PurchaseTotals(BigDecimal supplierReturns, long supplierInvoiceCount, BigDecimal supplierInvoiceAmount) {
    }

    record StockValueLine(String sku, String productName, String warehouseCode, long quantity,
                          BigDecimal averageCost, BigDecimal value) {
    }

    List<SalesLine> salesByProduct(Connection connection, ReportPeriod period) throws SQLException;

    SalesTotals salesTotals(Connection connection, ReportPeriod period) throws SQLException;

    List<SupplierPurchase> purchasesBySupplier(Connection connection, ReportPeriod period) throws SQLException;

    PurchaseTotals purchaseTotals(Connection connection, ReportPeriod period) throws SQLException;

    /** Positions currently holding stock, valued at their weighted average cost. */
    List<StockValueLine> stockValuation(Connection connection) throws SQLException;
}
