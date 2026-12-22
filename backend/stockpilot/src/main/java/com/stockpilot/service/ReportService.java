package com.stockpilot.service;

import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.report.ReportGenerator;
import com.stockpilot.report.ReportPeriod;
import com.stockpilot.report.ReportTable;
import com.stockpilot.report.ReportType;
import com.stockpilot.report.export.ReportExporter;
import com.stockpilot.security.SessionContext;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Runs the reports of F25 and exports their result (F27). Permission is enforced here, not only in the screens. */
public class ReportService extends ServiceSupport {
    private final Map<ReportType, ReportGenerator> generators = new EnumMap<>(ReportType.class);

    public ReportService(List<ReportGenerator> reportGenerators, ConnectionProvider connections,
                         TransactionManager transactions, SessionContext session) {
        super(connections, transactions, session);
        for (ReportGenerator generator : reportGenerators) {
            if (generators.put(generator.type(), generator) != null) {
                throw new IllegalArgumentException("Two generators are registered for " + generator.type() + ".");
            }
        }
    }

    public List<ReportType> availableReports() {
        authorize("REPORT_VIEW");
        return List.copyOf(generators.keySet());
    }

    /** Period dates are ignored for reports that describe the current state (see {@link ReportType#usesPeriod()}). */
    public ReportTable generate(ReportType type, LocalDate from, LocalDate to) {
        authorize("REPORT_VIEW");
        if (type == null) {
            throw new BusinessRuleException("Choose a report to run.");
        }
        ReportGenerator generator = generators.get(type);
        if (generator == null) {
            throw new BusinessRuleException("The report \"" + type.label() + "\" is not available.");
        }
        ReportPeriod period = null;
        if (type.usesPeriod()) {
            try {
                period = new ReportPeriod(from, to);
            } catch (IllegalArgumentException exception) {
                throw new BusinessRuleException(exception.getMessage(), exception);
            }
        }
        ReportPeriod chosen = period;
        return read(c -> generator.generate(c, chosen));
    }

    public void export(ReportTable table, ReportExporter exporter, Path target) {
        authorize("REPORT_VIEW");
        writeFile(table, exporter, target);
    }

    /** Shared by the services that export a table (reports and the activity log). */
    static void writeFile(ReportTable table, ReportExporter exporter, Path target) {
        if (table == null || exporter == null || target == null) {
            throw new BusinessRuleException("Run a report and choose a file before exporting.");
        }
        try {
            exporter.export(table, target);
        } catch (IOException exception) {
            throw new BusinessRuleException("The file could not be written. Check the location and try again.",
                    exception);
        }
    }
}
