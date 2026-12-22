package com.stockpilot.report;

import com.stockpilot.repository.ReportRepository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.util.List;

/** Fixed data standing in for the database, so report layout and arithmetic can be tested alone. */
class FakeReportRepository implements ReportRepository {
    List<SalesLine> sales = List.of();
    SalesTotals salesTotals = new SalesTotals(0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    List<SupplierPurchase> purchases = List.of();
    PurchaseTotals purchaseTotals = new PurchaseTotals(BigDecimal.ZERO, 0, BigDecimal.ZERO);
    List<StockValueLine> stock = List.of();
    ReportPeriod lastPeriod;

    @Override
    public List<SalesLine> salesByProduct(Connection connection, ReportPeriod period) {
        lastPeriod = period;
        return sales;
    }

    @Override
    public SalesTotals salesTotals(Connection connection, ReportPeriod period) {
        lastPeriod = period;
        return salesTotals;
    }

    @Override
    public List<SupplierPurchase> purchasesBySupplier(Connection connection, ReportPeriod period) {
        lastPeriod = period;
        return purchases;
    }

    @Override
    public PurchaseTotals purchaseTotals(Connection connection, ReportPeriod period) {
        return purchaseTotals;
    }

    @Override
    public List<StockValueLine> stockValuation(Connection connection) {
        return stock;
    }
}
