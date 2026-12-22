package com.stockpilot.report.export;

import com.stockpilot.report.ReportTable;

import java.io.IOException;
import java.nio.file.Path;

/** Turns a {@link ReportTable} into a file in one particular format. */
public interface ReportExporter {
    /** File extension without the dot, e.g. {@code csv}. */
    String fileExtension();

    /** The whole file content as text, exactly as it will be written. */
    String render(ReportTable table);

    void export(ReportTable table, Path target) throws IOException;
}
