package com.stockpilot.document;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class InvoiceDocumentTest {

    @Test
    void builderComputesTotalsAndRendersTheMandatoryParts() {
        InvoiceDocument invoice = InvoiceDocument.builder()
                .number("INV-000007").sale("SO-000007").issuedAt(LocalDateTime.of(2026, 12, 18, 10, 30))
                .line("A-1", "Widget", 12, new BigDecimal("20"))
                .line("B-2", "Gadget", 4, new BigDecimal("5.5"))
                .build();
        assertEquals(0, new BigDecimal("262").compareTo(invoice.total()));
        String text = invoice.render();
        assertTrue(text.contains("INVOICE INV-000007"));
        assertTrue(text.contains("Counter sale"));
        assertTrue(text.contains("262.000"));
    }

    @Test
    void optionalPartsAppearOnlyWhenSet() {
        String text = InvoiceDocument.builder().number("INV-1").sale("SO-1").issuedAt(LocalDateTime.now())
                .customer("Jane Doe").refunded(new BigDecimal("20.000")).line("A", "Widget", 1, BigDecimal.TEN)
                .build().render();
        assertTrue(text.contains("Customer: Jane Doe"));
        assertTrue(text.contains("Refunded by returns"));
    }

    @Test
    void refusesIncompleteInvoices() {
        assertThrows(NullPointerException.class, () -> InvoiceDocument.builder().sale("SO-1")
                .issuedAt(LocalDateTime.now()).line("A", "Widget", 1, BigDecimal.ONE).build());
        assertThrows(IllegalStateException.class, () -> InvoiceDocument.builder().number("INV-1").sale("SO-1")
                .issuedAt(LocalDateTime.now()).build());
    }
}
