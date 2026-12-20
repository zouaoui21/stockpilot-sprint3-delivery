package com.stockpilot.document;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Builder pattern: an invoice has many optional parts (customer, returns, notes) and a variable number of lines,
 * which would make a constructor unreadable. The builder validates the mandatory parts once in {@link Builder#build()}.
 */
public final class InvoiceDocument {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public record Line(String sku, String description, int quantity, BigDecimal unitPrice) {
        public BigDecimal total() {
            return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(3, RoundingMode.HALF_UP);
        }
    }

    private final String sellerName;
    private final String invoiceNumber;
    private final String saleNumber;
    private final LocalDateTime issuedAt;
    private final String customerName;
    private final String warehouseName;
    private final String soldBy;
    private final List<Line> lines;
    private final BigDecimal refundedAmount;
    private final String note;

    private InvoiceDocument(Builder builder) {
        this.sellerName = builder.sellerName;
        this.invoiceNumber = builder.invoiceNumber;
        this.saleNumber = builder.saleNumber;
        this.issuedAt = builder.issuedAt;
        this.customerName = builder.customerName;
        this.warehouseName = builder.warehouseName;
        this.soldBy = builder.soldBy;
        this.lines = List.copyOf(builder.lines);
        this.refundedAmount = builder.refundedAmount;
        this.note = builder.note;
    }

    public static Builder builder() {
        return new Builder();
    }

    public String invoiceNumber() {
        return invoiceNumber;
    }

    public List<Line> lines() {
        return lines;
    }

    public BigDecimal total() {
        return lines.stream().map(Line::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal refundedAmount() {
        return refundedAmount;
    }

    /** Plain-text rendering used by the invoice viewer and by printing. */
    public String render() {
        StringBuilder text = new StringBuilder();
        text.append(sellerName).append('\n');
        text.append("INVOICE ").append(invoiceNumber).append('\n');
        text.append("Date: ").append(DATE.format(issuedAt)).append("    Sale: ").append(saleNumber).append('\n');
        text.append("Customer: ").append(customerName == null ? "Counter sale" : customerName).append('\n');
        if (warehouseName != null) {
            text.append("Warehouse: ").append(warehouseName).append('\n');
        }
        if (soldBy != null) {
            text.append("Served by: ").append(soldBy).append('\n');
        }
        text.append('\n');
        text.append(String.format("%-14s %-30s %6s %12s %12s%n", "SKU", "Description", "Qty", "Unit price", "Total"));
        text.append("-".repeat(78)).append('\n');
        for (Line line : lines) {
            text.append(String.format("%-14s %-30s %6d %12s %12s%n", cut(line.sku(), 14), cut(line.description(), 30),
                    line.quantity(), line.unitPrice().setScale(3, RoundingMode.HALF_UP).toPlainString(),
                    line.total().toPlainString()));
        }
        text.append("-".repeat(78)).append('\n');
        text.append(String.format("%65s %12s%n", "TOTAL", total().toPlainString()));
        if (refundedAmount != null && refundedAmount.signum() > 0) {
            text.append(String.format("%65s %12s%n", "Refunded by returns", refundedAmount.toPlainString()));
        }
        if (note != null) {
            text.append('\n').append(note).append('\n');
        }
        return text.toString();
    }

    private static String cut(String value, int width) {
        return value.length() <= width ? value : value.substring(0, width - 1) + "…";
    }

    public static final class Builder {
        private String sellerName = "StockPilot";
        private String invoiceNumber;
        private String saleNumber;
        private LocalDateTime issuedAt;
        private String customerName;
        private String warehouseName;
        private String soldBy;
        private final List<Line> lines = new ArrayList<>();
        private BigDecimal refundedAmount;
        private String note;

        private Builder() {
        }

        public Builder seller(String name) { this.sellerName = name; return this; }
        public Builder number(String invoiceNumber) { this.invoiceNumber = invoiceNumber; return this; }
        public Builder sale(String saleNumber) { this.saleNumber = saleNumber; return this; }
        public Builder issuedAt(LocalDateTime issuedAt) { this.issuedAt = issuedAt; return this; }
        public Builder customer(String customerName) { this.customerName = customerName; return this; }
        public Builder warehouse(String warehouseName) { this.warehouseName = warehouseName; return this; }
        public Builder soldBy(String soldBy) { this.soldBy = soldBy; return this; }
        public Builder refunded(BigDecimal amount) { this.refundedAmount = amount; return this; }
        public Builder note(String note) { this.note = note; return this; }

        public Builder line(String sku, String description, int quantity, BigDecimal unitPrice) {
            lines.add(new Line(sku, description, quantity, unitPrice));
            return this;
        }

        public InvoiceDocument build() {
            Objects.requireNonNull(invoiceNumber, "invoice number");
            Objects.requireNonNull(saleNumber, "sale number");
            Objects.requireNonNull(issuedAt, "issue date");
            if (lines.isEmpty()) {
                throw new IllegalStateException("An invoice needs at least one line.");
            }
            return new InvoiceDocument(this);
        }
    }
}
