package com.stockpilot.report;

import java.util.List;

/**
 * The common, format-neutral result of every report and of the activity-log export: a title, column headers,
 * data rows, an optional totals row and free-text notes. Screens display it and exporters write it, so neither
 * needs to know which report produced it.
 */
public record ReportTable(String title, List<String> headers, List<List<String>> rows, List<String> totals,
                          List<String> notes) {
    public ReportTable {
        if (headers == null || headers.isEmpty()) {
            throw new IllegalArgumentException("A report needs at least one column.");
        }
        headers = List.copyOf(headers);
        rows = rows == null ? List.of() : rows.stream().map(ReportTable::clean).toList();
        totals = totals == null ? List.of() : clean(totals);
        notes = notes == null ? List.of() : List.copyOf(notes);
        int width = headers.size();
        for (List<String> row : rows) {
            if (row.size() != width) {
                throw new IllegalArgumentException("Every row must have " + width + " cells.");
            }
        }
        if (!totals.isEmpty() && totals.size() != width) {
            throw new IllegalArgumentException("The totals row must have " + width + " cells.");
        }
    }

    public boolean hasTotals() {
        return !totals.isEmpty();
    }

    private static List<String> clean(List<String> cells) {
        return cells.stream().map(cell -> cell == null ? "" : cell).toList();
    }
}
