package com.stockpilot.report.export;

import com.stockpilot.report.ReportTable;

import java.util.List;

/**
 * Comma- or semicolon-separated values. Excel in French locales expects a semicolon, so the delimiter is a choice.
 * The file starts with a UTF-8 byte-order mark so accents open correctly in Excel. Text cells that a spreadsheet
 * could run as a formula (starting with =, + - @) are prefixed with an apostrophe; plain numbers are left alone.
 */
public class CsvReportExporter extends AbstractReportExporter {
    public static final char COMMA = ',';
    public static final char SEMICOLON = ';';
    private static final String LINE_END = "\r\n";

    private final char delimiter;

    public CsvReportExporter() {
        this(COMMA);
    }

    public CsvReportExporter(char delimiter) {
        if (delimiter != COMMA && delimiter != SEMICOLON) {
            throw new IllegalArgumentException("The CSV delimiter must be a comma or a semicolon.");
        }
        this.delimiter = delimiter;
    }

    @Override
    public String fileExtension() {
        return "csv";
    }

    @Override
    protected void begin(StringBuilder out, ReportTable table) {
        out.append('\uFEFF');
    }

    @Override
    protected void writeHeader(StringBuilder out, ReportTable table) {
        line(out, table.headers());
    }

    @Override
    protected void writeRow(StringBuilder out, List<String> row) {
        line(out, row);
    }

    @Override
    protected void writeNotes(StringBuilder out, ReportTable table) {
        if (table.notes().isEmpty()) {
            return;
        }
        out.append(LINE_END);
        for (String note : table.notes()) {
            line(out, List.of(note));
        }
    }

    private void line(StringBuilder out, List<String> cells) {
        for (int index = 0; index < cells.size(); index++) {
            if (index > 0) {
                out.append(delimiter);
            }
            out.append(escape(cells.get(index)));
        }
        out.append(LINE_END);
    }

    String escape(String cell) {
        String value = neutralizeFormula(cell == null ? "" : cell);
        boolean quote = value.indexOf(delimiter) >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
        return quote ? '"' + value.replace("\"", "\"\"") + '"' : value;
    }

    private static String neutralizeFormula(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        boolean dangerous = first == '=' || first == '@' || first == '\t' || first == '\r'
                || ((first == '+' || first == '-') && !value.matches("[+-]?\\d+(\\.\\d+)?"));
        return dangerous ? "'" + value : value;
    }
}
