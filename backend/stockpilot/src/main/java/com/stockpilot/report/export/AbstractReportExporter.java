package com.stockpilot.report.export;

import com.stockpilot.report.ReportTable;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Template Method: the order of an export is fixed here (prepare, header, rows, totals, notes, finish) and cannot
 * be overridden, while each format supplies only the steps that differ. A CSV exporter exists today; a PDF
 * exporter would add its own steps without changing the sequence or any caller.
 */
public abstract class AbstractReportExporter implements ReportExporter {

    /** The template method. It is final so every format follows the same sequence. */
    @Override
    public final String render(ReportTable table) {
        Objects.requireNonNull(table, "table");
        StringBuilder out = new StringBuilder();
        begin(out, table);
        writeHeader(out, table);
        for (List<String> row : table.rows()) {
            writeRow(out, row);
        }
        if (table.hasTotals()) {
            writeTotals(out, table);
        }
        writeNotes(out, table);
        end(out, table);
        return out.toString();
    }

    @Override
    public final void export(ReportTable table, Path target) throws IOException {
        Objects.requireNonNull(target, "target");
        Files.write(target, render(table).getBytes(charset()));
    }

    // -------- steps every format must provide

    protected abstract void writeHeader(StringBuilder out, ReportTable table);

    protected abstract void writeRow(StringBuilder out, List<String> row);

    // -------- steps a format may customise; the defaults suit most formats

    /** Runs first: byte-order marks, document preamble. */
    protected void begin(StringBuilder out, ReportTable table) {
    }

    protected void writeTotals(StringBuilder out, ReportTable table) {
        writeRow(out, table.totals());
    }

    protected void writeNotes(StringBuilder out, ReportTable table) {
    }

    /** Runs last: closing markup. */
    protected void end(StringBuilder out, ReportTable table) {
    }

    protected Charset charset() {
        return StandardCharsets.UTF_8;
    }
}
