package com.stockpilot.report;

import com.stockpilot.repository.ReportRepository.PurchaseTotals;
import com.stockpilot.repository.ReportRepository.SalesLine;
import com.stockpilot.repository.ReportRepository.SalesTotals;
import com.stockpilot.repository.ReportRepository.StockValueLine;
import com.stockpilot.repository.ReportRepository.SupplierPurchase;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReportGeneratorsTest {
    private static final ReportPeriod PERIOD = new ReportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    private static String valueOf(ReportTable table, String measure) {
        return table.rows().stream().filter(row -> row.get(0).startsWith(measure)).findFirst().orElseThrow().get(1);
    }

    @Test
    void salesReportListsEachProductWithItsMarginAndTotals() throws SQLException {
        FakeReportRepository data = new FakeReportRepository();
        data.sales = List.of(new SalesLine("A1", "Widget", 10, d("200.000"), d("120.000")),
                new SalesLine("B2", "Gadget", 4, d("22.000"), d("8.000")));
        data.salesTotals = new SalesTotals(3, d("222.000"), d("20.000"), d("128.000"), BigDecimal.ZERO);

        ReportTable table = new SalesReportGenerator(data).generate(null, PERIOD);

        assertEquals(List.of("SKU", "Product", "Units sold", "Revenue", "Cost of goods", "Margin"), table.headers());
        assertEquals(List.of("A1", "Widget", "10", "200.000", "120.000", "80.000"), table.rows().get(0));
        assertEquals(List.of("Total", "", "14", "222.000", "128.000", "94.000"), table.totals());
        assertTrue(table.notes().get(0).startsWith("3 sale(s)"));
        assertTrue(table.notes().get(1).contains("20.000"), "the refund total is mentioned, not deducted");
        assertSame(PERIOD, data.lastPeriod);
    }

    @Test
    void salesReportWithNoSalesStillHasAZeroTotal() throws SQLException {
        ReportTable table = new SalesReportGenerator(new FakeReportRepository()).generate(null, PERIOD);
        assertTrue(table.rows().isEmpty());
        assertEquals(List.of("Total", "", "0", "0.000", "0.000", "0.000"), table.totals());
    }

    @Test
    void grossProfitSubtractsRefundsAndAddsBackTheCostOfRestockedGoods() {
        SalesTotals totals = new SalesTotals(5, d("1000.000"), d("100.000"), d("600.000"), d("50.000"));

        ReportTable table = new GrossProfitReportGenerator(new FakeReportRepository()).build(totals, PERIOD);

        assertEquals("900.000", valueOf(table, "Net revenue"));
        assertEquals("550.000", valueOf(table, "Net cost of goods"));
        assertEquals("350.000", valueOf(table, "Gross profit"));
        assertEquals("38.9 %", valueOf(table, "Gross margin"));
    }

    @Test
    void grossProfitCanBeNegativeAndMarginIsNotComputedWithoutRevenue() {
        SalesTotals loss = new SalesTotals(1, d("100.000"), BigDecimal.ZERO, d("150.000"), BigDecimal.ZERO);
        ReportTable lossTable = new GrossProfitReportGenerator(new FakeReportRepository()).build(loss, PERIOD);
        assertEquals("-50.000", valueOf(lossTable, "Gross profit"));
        assertEquals("-50.0 %", valueOf(lossTable, "Gross margin"));

        SalesTotals none = new SalesTotals(0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        ReportTable empty = new GrossProfitReportGenerator(new FakeReportRepository()).build(none, PERIOD);
        assertEquals("n/a", valueOf(empty, "Gross margin"));
    }

    @Test
    void purchasesReportTotalsReceiptsUnitsAndValue() throws SQLException {
        FakeReportRepository data = new FakeReportRepository();
        data.purchases = List.of(new SupplierPurchase("Acme", 2, 70, d("700.000")),
                new SupplierPurchase("Globex", 1, 5, d("12.500")));
        data.purchaseTotals = new PurchaseTotals(d("30.000"), 2, d("712.500"));

        ReportTable table = new PurchasesReportGenerator(data).generate(null, PERIOD);

        assertEquals(List.of("Acme", "2", "70", "700.000"), table.rows().get(0));
        assertEquals(List.of("Total", "3", "75", "712.500"), table.totals());
        assertTrue(table.notes().get(0).contains("30.000"));
        assertTrue(table.notes().get(1).startsWith("2 supplier invoice(s)"));
    }

    @Test
    void stockValuationUsesNoPeriodAndTotalsTheValue() throws SQLException {
        FakeReportRepository data = new FakeReportRepository();
        data.stock = List.of(new StockValueLine("A1", "Widget", "MAIN", 50, d("10.0000"), d("500.000")),
                new StockValueLine("A1", "Widget", "SHOP", 5, d("10.0000"), d("50.000")));

        ReportTable table = new StockValuationReportGenerator(data).generate(null, null);

        assertEquals(List.of("A1", "Widget", "MAIN", "50", "10.0000", "500.000"), table.rows().get(0));
        assertEquals("550.000", table.totals().get(5));
        assertEquals("55", table.totals().get(3));
        assertNull(data.lastPeriod, "a snapshot report never asks for a period");
    }

    @Test
    void everyGeneratorReportsItsOwnType() {
        FakeReportRepository data = new FakeReportRepository();
        assertEquals(ReportType.SALES, new SalesReportGenerator(data).type());
        assertEquals(ReportType.PURCHASES, new PurchasesReportGenerator(data).type());
        assertEquals(ReportType.GROSS_PROFIT, new GrossProfitReportGenerator(data).type());
        assertEquals(ReportType.STOCK_VALUATION, new StockValuationReportGenerator(data).type());
        assertFalse(ReportType.STOCK_VALUATION.usesPeriod());
        assertTrue(ReportType.SALES.usesPeriod());
    }
}
