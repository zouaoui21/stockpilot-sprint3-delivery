package com.stockpilot.report;

import com.stockpilot.repository.ReportRepository;
import com.stockpilot.repository.ReportRepository.SalesLine;
import com.stockpilot.repository.ReportRepository.SalesTotals;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Units, revenue, cost of goods and margin of every product sold during the period. */
public class SalesReportGenerator implements ReportGenerator {
    private final ReportRepository repository;

    public SalesReportGenerator(ReportRepository repository) {
        this.repository = repository;
    }

    @Override
    public ReportType type() {
        return ReportType.SALES;
    }

    @Override
    public ReportTable generate(Connection connection, ReportPeriod period) throws SQLException {
        List<SalesLine> lines = repository.salesByProduct(connection, period);
        SalesTotals totals = repository.salesTotals(connection, period);
        List<List<String>> rows = lines.stream().map(line -> List.of(line.sku(), line.productName(),
                ReportFormat.whole(line.quantity()), ReportFormat.amount(line.revenue()),
                ReportFormat.amount(line.cost()), ReportFormat.amount(line.revenue().subtract(line.cost())))).toList();
        long units = lines.stream().mapToLong(SalesLine::quantity).sum();
        var revenue = ReportFormat.sumOf(lines, SalesLine::revenue);
        var cost = ReportFormat.sumOf(lines, SalesLine::cost);
        return new ReportTable("Sales by product, " + period.from() + " to " + period.to(),
                List.of("SKU", "Product", "Units sold", "Revenue", "Cost of goods", "Margin"), rows,
                List.of("Total", "", ReportFormat.whole(units), ReportFormat.amount(revenue),
                        ReportFormat.amount(cost), ReportFormat.amount(revenue.subtract(cost))),
                List.of(totals.salesCount() + " sale(s) in the period.",
                        "Customer refunds of " + ReportFormat.amount(totals.refunds())
                                + " are not deducted here; see the Gross profit report."));
    }
}
