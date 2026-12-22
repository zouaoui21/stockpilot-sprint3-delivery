package com.stockpilot.service;

import com.stockpilot.activity.ActivityRecorder;
import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.ActivityLogEntry;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.repository.ActivityLogRepository;
import com.stockpilot.report.ReportTable;
import com.stockpilot.report.export.ReportExporter;
import com.stockpilot.security.SessionContext;

import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * The activity log (F28): records sensitive operations (as an {@link ActivityRecorder}) and lets authorized users
 * read and export them. Log lines are only ever added, never edited or removed.
 */
public class ActivityLogService extends ServiceSupport implements ActivityRecorder {
    public static final int ENTRY_LIMIT = 500;
    static final int MAX_ACTION_LENGTH = 80;
    static final int MAX_DESCRIPTION_LENGTH = 255;
    private static final System.Logger LOG = System.getLogger(ActivityLogService.class.getName());
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ActivityLogRepository repository;

    public ActivityLogService(ActivityLogRepository repository, ConnectionProvider connections,
                              TransactionManager transactions, SessionContext session) {
        super(connections, transactions, session);
        this.repository = repository;
    }

    /** Best effort, see {@link ActivityRecorder}: a failure is logged technically and never reaches the caller. */
    @Override
    public void record(AuthenticatedUser user, String actionType, String description) {
        if (user == null || actionType == null || actionType.isBlank()) {
            return;
        }
        String type = abbreviate(actionType.trim(), MAX_ACTION_LENGTH);
        String text = abbreviate(description == null || description.isBlank() ? type : description.trim(),
                MAX_DESCRIPTION_LENGTH);
        try {
            write(c -> {
                repository.insert(c, user.id(), type, text);
                return null;
            });
        } catch (RuntimeException exception) {
            LOG.log(System.Logger.Level.WARNING, "An activity log entry could not be saved.", exception);
        }
    }

    /** Newest first, at most {@link #ENTRY_LIMIT} lines. */
    public List<ActivityLogEntry> entries(ActivityLogFilter filter) {
        authorize("ACTIVITY_LOG_VIEW");
        ActivityLogFilter effective = filter == null ? ActivityLogFilter.none() : filter;
        if (effective.from() != null && effective.to() != null && effective.to().isBefore(effective.from())) {
            throw new BusinessRuleException("The end date cannot be before the start date.");
        }
        return read(c -> repository.entries(c, effective, ENTRY_LIMIT));
    }

    /** The log as a format-neutral table, so the same exporters used for reports can write it. */
    public static ReportTable toTable(List<ActivityLogEntry> entries) {
        List<List<String>> rows = entries.stream().map(e -> List.of(STAMP.format(e.createdAt()), e.username(),
                e.actionType(), e.description())).toList();
        return new ReportTable("Activity log", List.of("Date", "User", "Action", "Details"), rows, List.of(), List.of());
    }

    public void export(List<ActivityLogEntry> entries, ReportExporter exporter, Path target) {
        authorize("ACTIVITY_LOG_VIEW");
        ReportService.writeFile(entries == null ? null : toTable(entries), exporter, target);
    }

    static String abbreviate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
