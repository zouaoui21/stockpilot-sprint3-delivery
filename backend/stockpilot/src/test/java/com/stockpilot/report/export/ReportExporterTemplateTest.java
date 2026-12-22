package com.stockpilot.report.export;

import com.stockpilot.report.ReportTable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Proves the Template Method: the sequence is fixed in the base class and a subclass only fills in the steps. */
class ReportExporterTemplateTest {

    private static final class RecordingExporter extends AbstractReportExporter {
        final List<String> calls = new ArrayList<>();

        @Override
        public String fileExtension() {
            return "txt";
        }

        @Override
        protected void begin(StringBuilder out, ReportTable table) {
            calls.add("begin");
        }

        @Override
        protected void writeHeader(StringBuilder out, ReportTable table) {
            calls.add("header");
        }

        @Override
        protected void writeRow(StringBuilder out, List<String> row) {
            calls.add("row:" + row.get(0));
        }

        @Override
        protected void writeNotes(StringBuilder out, ReportTable table) {
            calls.add("notes");
        }

        @Override
        protected void end(StringBuilder out, ReportTable table) {
            calls.add("end");
        }
    }

    @Test
    void stepsRunInTheFixedOrderWithTotalsAfterTheRows() {
        RecordingExporter exporter = new RecordingExporter();
        ReportTable table = new ReportTable("T", List.of("A"), List.of(List.of("1"), List.of("2")), List.of("sum"),
                List.of("n"));

        exporter.render(table);

        assertEquals(List.of("begin", "header", "row:1", "row:2", "row:sum", "notes", "end"), exporter.calls);
    }

    @Test
    void totalsAreSkippedWhenTheTableHasNone() {
        RecordingExporter exporter = new RecordingExporter();
        exporter.render(new ReportTable("T", List.of("A"), List.of(List.of("1")), null, null));
        assertEquals(List.of("begin", "header", "row:1", "notes", "end"), exporter.calls);
    }

    @Test
    void theTemplateMethodsCannotBeOverridden() throws NoSuchMethodException {
        assertTrue(Modifier.isFinal(AbstractReportExporter.class.getMethod("render", ReportTable.class).getModifiers()));
        assertTrue(Modifier.isFinal(AbstractReportExporter.class
                .getMethod("export", ReportTable.class, java.nio.file.Path.class).getModifiers()));
    }

    @Test
    void aNullTableIsRejected() {
        assertThrows(NullPointerException.class, () -> new RecordingExporter().render(null));
    }
}
