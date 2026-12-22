package com.stockpilot.report;

import com.stockpilot.repository.ReportRepository;
import com.stockpilot.repository.ReportRepository.StockValueLine;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** What the stock on hand is worth right now, at weighted average cost (the method selected in the specification). */
public class StockValuationReportGenerator implements ReportGenerator {
    private final ReportRepository repository;

    public StockValuationReportGenerator(ReportRepository repository) {
        this.repository = repository;
    }

    @Override
    public ReportType type() {
        return ReportType.STOCK_VALUATION;
    }

    @Override
    public ReportTable generate(Connection connection, ReportPeriod ignoredPeriod) throws SQLException {
        List<StockValueLine> lines = repository.stockValuation(connection);
        List<List<String>> rows = lines.stream().map(l -> List.of(l.sku(), l.productName(), l.warehouseCode(),
                ReportFormat.whole(l.quantity()), ReportFormat.unitCost(l.averageCost()),
                ReportFormat.amount(l.value()))).toList();
        return new ReportTable("Estimated stock value (current)",
                List.of("SKU", "Product", "Warehouse", "Quantity", "Average cost", "Stock value"), rows,
                List.of("Total", "", "", ReportFormat.whole(lines.stream().mapToLong(StockValueLine::quantity).sum()),
                        "", ReportFormat.amount(ReportFormat.sumOf(lines, StockValueLine::value))),
                List.of("Valued at weighted average cost as of now. Positions with no stock are not listed."));
    }
}
