package com.stockpilot.report;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReportTableTest {

    @Test
    void nullCellsBecomeEmptyText() {
        ReportTable table = new ReportTable("T", List.of("A", "B"), List.<List<String>>of(Arrays.asList("x", null)),
                null, null);
        assertEquals(List.of("x", ""), table.rows().get(0));
        assertFalse(table.hasTotals());
        assertTrue(table.notes().isEmpty());
    }

    @Test
    void everyRowMustMatchTheHeaderWidth() {
        assertThrows(IllegalArgumentException.class,
                () -> new ReportTable("T", List.of("A", "B"), List.of(List.of("only one")), null, null));
    }

    @Test
    void theTotalsRowMustMatchTheHeaderWidth() {
        assertThrows(IllegalArgumentException.class,
                () -> new ReportTable("T", List.of("A", "B"), List.of(), List.of("1"), null));
    }

    @Test
    void aReportNeedsAtLeastOneColumn() {
        assertThrows(IllegalArgumentException.class, () -> new ReportTable("T", List.of(), List.of(), null, null));
    }

    @Test
    void theTableCannotBeModifiedAfterCreation() {
        ReportTable table = new ReportTable("T", List.of("A"), List.of(List.of("1")), List.of("1"), List.of("n"));
        assertThrows(UnsupportedOperationException.class, () -> table.rows().add(List.of("2")));
        assertThrows(UnsupportedOperationException.class, () -> table.headers().add("B"));
    }
}
