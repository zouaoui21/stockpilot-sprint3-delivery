package com.stockpilot.report;

import com.stockpilot.repository.ReportRepository;
import com.stockpilot.repository.ReportRepository.SalesTotals;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Gross profit = (sales revenue - customer refunds) - (cost of goods sold - cost of goods put back in stock).
 * Costs are the unit costs frozen on each sale line when the sale was made, so later purchases never rewrite
 * history (principle 6 of the specification).
 */
public class GrossProfitReportGenerator implements ReportGenerator {
    private final ReportRepository repository;

    public GrossProfitReportGenerator(ReportRepository repository) {
        this.repository = repository;
    }

    @Override
    public ReportType type() {
        return ReportType.GROSS_PROFIT;
    }

    @Override
    public ReportTable generate(Connection connection, ReportPeriod period) throws SQLException {
        return build(repository.salesTotals(connection, period), period);
    }

    /** Pure calculation, separated from the database so it can be tested directly. */
    ReportTable build(SalesTotals totals, ReportPeriod period) {
        BigDecimal netRevenue = totals.revenue().subtract(totals.refunds());
        BigDecimal netCost = totals.costOfGoodsSold().subtract(totals.restockedReturnCost());
        BigDecimal profit = netRevenue.subtract(netCost);
        String margin = netRevenue.signum() <= 0 ? "n/a"
                : profit.multiply(BigDecimal.valueOf(100)).divide(netRevenue, 1, RoundingMode.HALF_UP).toPlainString() + " %";
        List<List<String>> rows = List.of(
                List.of("Sales revenue (" + totals.salesCount() + " sale(s))", ReportFormat.amount(totals.revenue())),
                List.of("Customer refunds", ReportFormat.amount(totals.refunds())),
                List.of("Net revenue", ReportFormat.amount(netRevenue)),
                List.of("Cost of goods sold", ReportFormat.amount(totals.costOfGoodsSold())),
                List.of("Cost of returned goods put back in stock", ReportFormat.amount(totals.restockedReturnCost())),
                List.of("Net cost of goods", ReportFormat.amount(netCost)),
                List.of("Gross profit", ReportFormat.amount(profit)),
                List.of("Gross margin", margin));
        return new ReportTable("Gross profit, " + period.from() + " to " + period.to(),
                List.of("Measure", "Amount"), rows, List.of(),
                List.of("Returns are counted in the period in which they were recorded.",
                        "Cost of goods uses the unit cost saved on each sale at the time of the sale."));
    }
}
