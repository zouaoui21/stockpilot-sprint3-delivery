package com.stockpilot.report.export;

import com.stockpilot.report.ReportTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CsvReportExporterTest {
    private static final String BOM = "\uFEFF";

    private static ReportTable sample() {
        return new ReportTable("Sample", List.of("SKU", "Product", "Total"),
                List.of(List.of("A1", "Widget", "10.000"), List.of("B2", "Gadget", "-4.500")),
                List.of("Total", "", "5.500"), List.of("First note"));
    }

    @Test
    void writesHeaderRowsTotalsAndNotesWithCrLfLines() {
        String csv = new CsvReportExporter().render(sample());
        assertEquals(BOM + "SKU,Product,Total\r\nA1,Widget,10.000\r\nB2,Gadget,-4.500\r\nTotal,,5.500\r\n"
                + "\r\nFirst note\r\n", csv);
    }

    @Test
    void semicolonDelimiterIsUsedWhenRequested() {
        String csv = new CsvReportExporter(';').render(sample());
        assertTrue(csv.startsWith(BOM + "SKU;Product;Total\r\n"));
    }

    @Test
    void onlyCommaAndSemicolonAreAcceptedAsDelimiters() {
        assertThrows(IllegalArgumentException.class, () -> new CsvReportExporter('|'));
    }

    @Test
    void cellsContainingTheDelimiterQuotesOrNewlinesAreQuoted() {
        CsvReportExporter exporter = new CsvReportExporter();
        assertEquals("\"a,b\"", exporter.escape("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", exporter.escape("say \"hi\""));
        assertEquals("\"line1\nline2\"", exporter.escape("line1\nline2"));
        assertEquals("plain", exporter.escape("plain"));
        assertEquals("", exporter.escape(null));
        assertEquals("a,b", new CsvReportExporter(';').escape("a,b"), "a comma needs no quotes with a semicolon delimiter");
    }

    @Test
    void textThatASpreadsheetCouldRunAsAFormulaIsDefused() {
        CsvReportExporter exporter = new CsvReportExporter();
        assertEquals("'=1+1", exporter.escape("=1+1"));
        assertEquals("'@cmd", exporter.escape("@cmd"));
        assertEquals("'-abc", exporter.escape("-abc"));
        assertEquals("'+33 1 22", exporter.escape("+33 1 22"));
    }

    @Test
    void negativeAndSignedNumbersAreLeftAsNumbers() {
        CsvReportExporter exporter = new CsvReportExporter();
        assertEquals("-4.500", exporter.escape("-4.500"));
        assertEquals("+12", exporter.escape("+12"));
        assertEquals("-7", exporter.escape("-7"));
    }

    @Test
    void aTableWithoutTotalsOrNotesHasOnlyHeaderAndRows() {
        ReportTable table = new ReportTable("T", List.of("A"), List.of(List.of("1")), null, null);
        assertEquals(BOM + "A\r\n1\r\n", new CsvReportExporter().render(table));
    }

    @Test
    void exportWritesUtf8BytesIncludingAccents(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("out.csv");
        ReportTable table = new ReportTable("T", List.of("Name"), List.of(List.of("Café Crème")), null, null);

        new CsvReportExporter().export(table, file);

        byte[] bytes = Files.readAllBytes(file);
        assertEquals((byte) 0xEF, bytes[0], "UTF-8 byte-order mark");
        assertTrue(new String(bytes, StandardCharsets.UTF_8).contains("Café Crème"));
    }

    @Test
    void exportToAMissingFolderFailsWithAnIoException(@TempDir Path directory) {
        Path file = directory.resolve("missing").resolve("out.csv");
        assertThrows(IOException.class, () -> new CsvReportExporter().export(sample(), file));
    }

    @Test
    void theFileExtensionIsCsv() {
        assertEquals("csv", new CsvReportExporter().fileExtension());
    }
}
