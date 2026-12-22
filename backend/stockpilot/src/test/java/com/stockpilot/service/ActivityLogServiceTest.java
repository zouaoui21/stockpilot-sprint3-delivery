package com.stockpilot.service;

import com.stockpilot.model.ActivityLogEntry;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.repository.ActivityLogRepository;
import com.stockpilot.report.ReportTable;
import com.stockpilot.report.export.CsvReportExporter;
import com.stockpilot.security.AccessDeniedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.stockpilot.service.UnitTestSupport.connections;
import static com.stockpilot.service.UnitTestSupport.sessionWith;
import static com.stockpilot.service.UnitTestSupport.transactions;
import static org.junit.jupiter.api.Assertions.*;

class ActivityLogServiceTest {

    private static final class FakeRepository implements ActivityLogRepository {
        record Inserted(long userId, String action, String description) {
        }

        final List<Inserted> inserted = new ArrayList<>();
        List<ActivityLogEntry> stored = List.of();
        ActivityLogFilter lastFilter;
        int lastLimit;
        boolean failOnInsert;

        @Override
        public void insert(Connection connection, long userId, String actionType, String description)
                throws SQLException {
            if (failOnInsert) {
                throw new SQLException("disk full");
            }
            inserted.add(new Inserted(userId, actionType, description));
        }

        @Override
        public List<ActivityLogEntry> entries(Connection connection, ActivityLogFilter filter, int limit) {
            lastFilter = filter;
            lastLimit = limit;
            return stored;
        }
    }

    private static ActivityLogService service(FakeRepository repository, String... permissions) {
        return new ActivityLogService(repository, connections(), transactions(), sessionWith(permissions));
    }

    @Test
    void recordStoresTheUserTheActionAndTheDescription() {
        FakeRepository repository = new FakeRepository();
        AuthenticatedUser user = UnitTestSupport.user();

        service(repository).record(user, "SALE_COMPLETE", "Complete sale (INV-000001)");

        assertEquals(List.of(new FakeRepository.Inserted(7, "SALE_COMPLETE", "Complete sale (INV-000001)")),
                repository.inserted);
    }

    @Test
    void recordingNeedsNoPermissionBecauseItIsDoneOnBehalfOfTheSystem() {
        FakeRepository repository = new FakeRepository();
        service(repository).record(UnitTestSupport.user(), "X", "something happened");
        assertEquals(1, repository.inserted.size());
    }

    @Test
    void recordShortensTextThatWouldNotFitTheColumns() {
        FakeRepository repository = new FakeRepository();
        service(repository).record(UnitTestSupport.user(), "A".repeat(200), "D".repeat(600));
        FakeRepository.Inserted line = repository.inserted.get(0);
        assertEquals(ActivityLogService.MAX_ACTION_LENGTH, line.action().length());
        assertEquals(ActivityLogService.MAX_DESCRIPTION_LENGTH, line.description().length());
        assertTrue(line.description().endsWith("…"));
    }

    @Test
    void aMissingDescriptionFallsBackToTheActionType() {
        FakeRepository repository = new FakeRepository();
        service(repository).record(UnitTestSupport.user(), "STOCK_ADJUST", "  ");
        assertEquals("STOCK_ADJUST", repository.inserted.get(0).description());
    }

    @Test
    void recordIgnoresCallsWithoutAUserOrAnAction() {
        FakeRepository repository = new FakeRepository();
        ActivityLogService service = service(repository);
        service.record(null, "X", "y");
        service.record(UnitTestSupport.user(), null, "y");
        service.record(UnitTestSupport.user(), "   ", "y");
        assertTrue(repository.inserted.isEmpty());
    }

    @Test
    void aFailureWhileLoggingNeverReachesTheCaller() {
        FakeRepository repository = new FakeRepository();
        repository.failOnInsert = true;
        assertDoesNotThrow(() -> service(repository).record(UnitTestSupport.user(), "X", "y"));
    }

    @Test
    void readingTheLogRequiresThePermission() {
        ActivityLogService service = service(new FakeRepository(), "DASHBOARD_VIEW");
        assertThrows(AccessDeniedException.class, () -> service.entries(null));
        assertThrows(AccessDeniedException.class, () -> service.export(List.of(), new CsvReportExporter(), Path.of("x")));
    }

    @Test
    void entriesPassTheFilterAndTheLimitToTheRepository() {
        FakeRepository repository = new FakeRepository();
        ActivityLogEntry entry = new ActivityLogEntry(1, LocalDateTime.of(2026, 12, 22, 9, 30), "admin", "SALE_COMPLETE",
                "Complete sale");
        repository.stored = List.of(entry);
        ActivityLogFilter filter = new ActivityLogFilter(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 22), "adm", null);

        List<ActivityLogEntry> result = service(repository, "ACTIVITY_LOG_VIEW").entries(filter);

        assertEquals(List.of(entry), result);
        assertSame(filter, repository.lastFilter);
        assertEquals(ActivityLogService.ENTRY_LIMIT, repository.lastLimit);
    }

    @Test
    void aNullFilterMeansNoFilter() {
        FakeRepository repository = new FakeRepository();
        service(repository, "ACTIVITY_LOG_VIEW").entries(null);
        assertEquals(ActivityLogFilter.none(), repository.lastFilter);
    }

    @Test
    void aReversedDateRangeIsRefused() {
        ActivityLogService service = service(new FakeRepository(), "ACTIVITY_LOG_VIEW");
        assertThrows(BusinessRuleException.class, () -> service.entries(new ActivityLogFilter(
                LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 1), null, null)));
    }

    @Test
    void theLogCanBeTurnedIntoATableForExport(@TempDir Path directory) throws Exception {
        ActivityLogEntry entry = new ActivityLogEntry(1, LocalDateTime.of(2026, 12, 22, 9, 30, 5), "admin",
                "GOODS_RECEIPT_CREATE", "Receive goods, order 12");
        ReportTable table = ActivityLogService.toTable(List.of(entry));
        assertEquals(List.of("Date", "User", "Action", "Details"), table.headers());
        assertEquals(List.of("2026-12-22 09:30:05", "admin", "GOODS_RECEIPT_CREATE", "Receive goods, order 12"),
                table.rows().get(0));

        Path file = directory.resolve("log.csv");
        service(new FakeRepository(), "ACTIVITY_LOG_VIEW").export(List.of(entry), new CsvReportExporter(), file);
        assertTrue(Files.readString(file).contains("\"Receive goods, order 12\""));
    }
}
