package com.stockpilot.report;

import com.stockpilot.repository.ReportRepository;
import com.stockpilot.repository.ReportRepository.PurchaseTotals;
import com.stockpilot.repository.ReportRepository.SupplierPurchase;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Goods received from each supplier during the period, valued at the cost on the purchase order. */
public class PurchasesReportGenerator implements ReportGenerator {
    private final ReportRepository repository;

    public PurchasesReportGenerator(ReportRepository repository) {
        this.repository = repository;
    }

    @Override
    public ReportType type() {
        return ReportType.PURCHASES;
    }

    @Override
    public ReportTable generate(Connection connection, ReportPeriod period) throws SQLException {
        List<SupplierPurchase> purchases = repository.purchasesBySupplier(connection, period);
        PurchaseTotals totals = repository.purchaseTotals(connection, period);
        List<List<String>> rows = purchases.stream().map(p -> List.of(p.supplier(), ReportFormat.whole(p.receipts()),
                ReportFormat.whole(p.quantity()), ReportFormat.amount(p.value()))).toList();
        return new ReportTable("Purchases by supplier, " + period.from() + " to " + period.to(),
                List.of("Supplier", "Receipts", "Units received", "Value received"), rows,
                List.of("Total", ReportFormat.whole(purchases.stream().mapToLong(SupplierPurchase::receipts).sum()),
                        ReportFormat.whole(purchases.stream().mapToLong(SupplierPurchase::quantity).sum()),
                        ReportFormat.amount(ReportFormat.sumOf(purchases, SupplierPurchase::value))),
                List.of("Goods sent back to suppliers in the period: " + ReportFormat.amount(totals.supplierReturns()) + ".",
                        totals.supplierInvoiceCount() + " supplier invoice(s) dated in the period, totalling "
                                + ReportFormat.amount(totals.supplierInvoiceAmount()) + "."));
    }
}
