package com.stockpilot.service;

import com.stockpilot.report.ReportGenerator;
import com.stockpilot.report.ReportPeriod;
import com.stockpilot.report.ReportTable;
import com.stockpilot.report.ReportType;
import com.stockpilot.report.export.CsvReportExporter;
import com.stockpilot.security.AccessDeniedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static com.stockpilot.service.UnitTestSupport.connections;
import static com.stockpilot.service.UnitTestSupport.sessionWith;
import static com.stockpilot.service.UnitTestSupport.transactions;
import static org.junit.jupiter.api.Assertions.*;

class ReportServiceTest {
    private static final ReportTable TABLE = new ReportTable("Fake", List.of("A"), List.of(List.of("1")), null, null);

    /** Records the period it receives so the test can check what the service passed down. */
    private static final class FakeGenerator implements ReportGenerator {
        private final ReportType type;
        final List<ReportPeriod> periods = new ArrayList<>();

        FakeGenerator(ReportType type) {
            this.type = type;
        }

        @Override
        public ReportType type() {
            return type;
        }

        @Override
        public ReportTable generate(Connection connection, ReportPeriod period) {
            periods.add(period);
            return TABLE;
        }
    }

    private static ReportService service(com.stockpilot.security.SessionContext session, ReportGenerator... generators) {
        return new ReportService(List.of(generators), connections(), transactions(), session);
    }

    @Test
    void everyOperationNeedsTheReportPermission() {
        ReportService service = service(sessionWith("DASHBOARD_VIEW"), new FakeGenerator(ReportType.SALES));
        LocalDate day = LocalDate.of(2026, 12, 1);
        assertThrows(AccessDeniedException.class, service::availableReports);
        assertThrows(AccessDeniedException.class, () -> service.generate(ReportType.SALES, day, day));
        assertThrows(AccessDeniedException.class, () -> service.export(TABLE, new CsvReportExporter(), Path.of("x.csv")));
        assertThrows(AccessDeniedException.class, () -> service(new com.stockpilot.security.SessionContext())
                .generate(ReportType.SALES, day, day), "nobody is signed in");
    }

    @Test
    void aPeriodReportReceivesTheChosenPeriod() {
        FakeGenerator sales = new FakeGenerator(ReportType.SALES);
        ReportService service = service(sessionWith("REPORT_VIEW"), sales);

        ReportTable result = service.generate(ReportType.SALES, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        assertSame(TABLE, result);
        assertEquals(new ReportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)), sales.periods.get(0));
    }

    @Test
    void aSnapshotReportIgnoresTheDatesAndNeverFailsBecauseOfThem() {
        FakeGenerator stock = new FakeGenerator(ReportType.STOCK_VALUATION);
        ReportService service = service(sessionWith("REPORT_VIEW"), stock);

        service.generate(ReportType.STOCK_VALUATION, null, null);

        assertNull(stock.periods.get(0));
    }

    @Test
    void invalidPeriodsBecomeBusinessRuleErrorsWithAReadableMessage() {
        ReportService service = service(sessionWith("REPORT_VIEW"), new FakeGenerator(ReportType.SALES));
        BusinessRuleException reversed = assertThrows(BusinessRuleException.class, () -> service.generate(
                ReportType.SALES, LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 1)));
        assertTrue(reversed.getMessage().contains("end date"));
        assertThrows(BusinessRuleException.class, () -> service.generate(ReportType.SALES, null, LocalDate.now()));
    }

    @Test
    void aReportMustBeChosenAndRegistered() {
        ReportService service = service(sessionWith("REPORT_VIEW"), new FakeGenerator(ReportType.SALES));
        LocalDate day = LocalDate.of(2026, 12, 1);
        assertThrows(BusinessRuleException.class, () -> service.generate(null, day, day));
        assertThrows(BusinessRuleException.class, () -> service.generate(ReportType.PURCHASES, day, day));
    }

    @Test
    void availableReportsFollowTheEnumOrderRegardlessOfRegistrationOrder() {
        ReportService service = service(sessionWith("REPORT_VIEW"), new FakeGenerator(ReportType.STOCK_VALUATION),
                new FakeGenerator(ReportType.SALES));
        assertEquals(List.of(ReportType.SALES, ReportType.STOCK_VALUATION), service.availableReports());
    }

    @Test
    void twoGeneratorsForTheSameReportAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> service(sessionWith("REPORT_VIEW"),
                new FakeGenerator(ReportType.SALES), new FakeGenerator(ReportType.SALES)));
    }

    @Test
    void exportWritesTheFile(@TempDir Path directory) throws Exception {
        ReportService service = service(sessionWith("REPORT_VIEW"));
        Path file = directory.resolve("report.csv");

        service.export(TABLE, new CsvReportExporter(), file);

        assertTrue(Files.readString(file).contains("A\r\n1\r\n"));
    }

    @Test
    void exportProblemsAreReportedAsBusinessRuleErrors(@TempDir Path directory) {
        ReportService service = service(sessionWith("REPORT_VIEW"));
        assertThrows(BusinessRuleException.class, () -> service.export(TABLE, new CsvReportExporter(),
                directory.resolve("missing-folder").resolve("report.csv")));
        assertThrows(BusinessRuleException.class, () -> service.export(null, new CsvReportExporter(), directory));
    }
}
