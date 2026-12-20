package com.stockpilot.controller;

import com.stockpilot.model.*;
import com.stockpilot.service.PurchaseOrderInput;
import com.stockpilot.service.PurchaseOrderLineInput;
import com.stockpilot.service.PurchaseOrderService;
import com.stockpilot.service.ReceiptLineInput;
import com.stockpilot.service.SupplierInvoiceInput;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Dialogs shared by the purchase-order and goods-receipt workspaces. */
final class PurchasingDialogs {
    private PurchasingDialogs() {
    }

    /** New or edited draft order. Returns the input when the user clicks Save; validation happens in the service. */
    static Optional<PurchaseOrderInput> editOrder(String title, List<Supplier> suppliers, List<Warehouse> warehouses,
                                                  List<Product> products, PurchaseOrder existing,
                                                  List<PurchaseOrderLine> existingLines) {
        ComboBox<Supplier> supplier = Ui.combo("Select supplier", Supplier::name);
        supplier.getItems().setAll(suppliers);
        ComboBox<Warehouse> warehouse = Ui.combo("Destination warehouse", w -> w.code() + " — " + w.name());
        warehouse.getItems().setAll(warehouses);
        DatePicker expected = new DatePicker();
        expected.setPromptText("Expected delivery (optional)");
        TextField notes = Ui.field("Notes (optional)");
        ProductLineEditor lines = new ProductLineEditor(products, true);
        if (existing != null) {
            suppliers.stream().filter(s -> s.id() == existing.supplierId()).findFirst().ifPresent(supplier::setValue);
            warehouses.stream().filter(w -> w.id() == existing.warehouseId()).findFirst().ifPresent(warehouse::setValue);
            expected.setValue(existing.expectedDate());
            notes.setText(existing.notes() == null ? "" : existing.notes());
            List<ProductLineEditor.Row> rows = new ArrayList<>();
            for (PurchaseOrderLine line : existingLines) {
                Product product = products.stream().filter(p -> p.id() == line.productId()).findFirst()
                        .orElse(new Product(line.productId(), line.sku(), null, line.productName(), null, 0, null,
                                BigDecimal.ZERO, false));
                rows.add(new ProductLineEditor.Row(product, line.orderedQuantity(), line.unitCost()));
            }
            lines.setRows(rows);
        }
        GridPane header = form();
        header.addRow(0, new Label("Supplier"), supplier, new Label("Warehouse"), warehouse);
        header.addRow(1, new Label("Expected"), expected, new Label("Notes"), notes);

        Dialog<PurchaseOrderInput> dialog = new Dialog<>();
        dialog.setTitle(title);
        ButtonType save = new ButtonType("Save draft", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, save);
        dialog.getDialogPane().setContent(new VBox(12, header, new Separator(), lines.node()));
        dialog.getDialogPane().setPrefWidth(860);
        dialog.setResizable(true);
        dialog.getDialogPane().lookupButton(save).addEventFilter(ActionEvent.ACTION, event -> {
            if (lines.rows().isEmpty()) {
                event.consume();
                Ui.error("Add at least one product line.");
            }
        });
        dialog.setResultConverter(button -> button != save ? null : new PurchaseOrderInput(
                supplier.getValue() == null ? null : supplier.getValue().id(),
                warehouse.getValue() == null ? null : warehouse.getValue().id(),
                expected.getValue(), notes.getText(),
                lines.rows().stream().map(r -> new PurchaseOrderLineInput(r.product().id(), r.quantity(), r.unitCost()))
                        .toList()));
        return dialog.showAndWait();
    }

    record ReceiptForm(List<ReceiptLineInput> lines, String notes) {
    }

    /** Full or partial receipt: one "receive now" field per line, prefilled with the remaining quantity. */
    static Optional<ReceiptForm> receive(PurchaseOrder order, List<PurchaseOrderLine> lines) {
        GridPane grid = form();
        String[] headers = {"SKU", "Product", "Ordered", "Received", "Remaining", "Receive now", "Actual unit cost"};
        for (int i = 0; i < headers.length; i++) {
            Label label = new Label(headers[i]);
            label.getStyleClass().add("field-label");
            grid.add(label, i, 0);
        }
        List<TextField> quantities = new ArrayList<>();
        List<TextField> costs = new ArrayList<>();
        int row = 1;
        for (PurchaseOrderLine line : lines) {
            TextField quantity = Ui.field("0");
            quantity.setPrefColumnCount(6);
            quantity.setText(line.remainingQuantity() > 0 ? String.valueOf(line.remainingQuantity()) : "");
            quantity.setDisable(line.remainingQuantity() == 0);
            TextField cost = Ui.field(Ui.cost(line.unitCost()));
            cost.setPrefColumnCount(8);
            cost.setDisable(line.remainingQuantity() == 0);
            quantities.add(quantity);
            costs.add(cost);
            grid.addRow(row++, new Label(line.sku()), new Label(line.productName()),
                    new Label(String.valueOf(line.orderedQuantity())), new Label(String.valueOf(line.receivedQuantity())),
                    new Label(String.valueOf(line.remainingQuantity())), quantity, cost);
        }
        TextField notes = Ui.field("Delivery note or comment (optional)");
        Label hint = new Label("Leave a quantity at 0 or empty to skip a line. Leave the actual cost empty to use the "
                + "ordered cost. Received goods update stock and the weighted average cost immediately.");
        hint.setWrapText(true);
        hint.getStyleClass().add("text-secondary");
        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(Math.min(360, 40 + lines.size() * 38));

        Dialog<ReceiptForm> dialog = new Dialog<>();
        dialog.setTitle("Receive goods — " + order.orderNumber());
        dialog.setHeaderText(order.supplierName() + " → " + order.warehouseName());
        ButtonType confirm = new ButtonType("Record receipt", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, confirm);
        dialog.getDialogPane().setContent(new VBox(10, hint, scroll, notes));
        dialog.getDialogPane().setPrefWidth(900);
        dialog.setResizable(true);
        List<ReceiptLineInput> result = new ArrayList<>();
        dialog.getDialogPane().lookupButton(confirm).addEventFilter(ActionEvent.ACTION, event -> {
            result.clear();
            try {
                for (int i = 0; i < lines.size(); i++) {
                    int quantity = Ui.parseQuantity(quantities.get(i).getText(), "Quantity for " + lines.get(i).sku());
                    if (quantity != 0) {
                        result.add(new ReceiptLineInput(lines.get(i).id(), quantity,
                                Ui.parseAmount(costs.get(i).getText(), "Actual cost for " + lines.get(i).sku(), false)));
                    }
                }
                if (result.isEmpty()) {
                    throw new IllegalArgumentException("Enter a received quantity for at least one line.");
                }
            } catch (IllegalArgumentException exception) {
                event.consume();
                Ui.error(exception.getMessage());
            }
        });
        dialog.setResultConverter(button -> button == confirm ? new ReceiptForm(List.copyOf(result), notes.getText()) : null);
        return dialog.showAndWait();
    }

    static void showDetails(PurchaseOrderService service, PurchaseOrder order) {
        Ui.run(null, "", () -> new Object[]{service.lines(order.id()), service.receipts("", order.id()),
                service.supplierInvoices("", order.id())}, data -> {
            @SuppressWarnings("unchecked") List<PurchaseOrderLine> lines = (List<PurchaseOrderLine>) data[0];
            @SuppressWarnings("unchecked") List<GoodsReceipt> receipts = (List<GoodsReceipt>) data[1];
            @SuppressWarnings("unchecked") List<SupplierInvoice> invoices = (List<SupplierInvoice>) data[2];

            TableView<PurchaseOrderLine> lineTable = Ui.table("No lines.");
            Ui.column(lineTable, "SKU", PurchaseOrderLine::sku);
            Ui.column(lineTable, "Product", PurchaseOrderLine::productName);
            Ui.numberColumn(lineTable, "Ordered", PurchaseOrderLine::orderedQuantity);
            Ui.numberColumn(lineTable, "Received", PurchaseOrderLine::receivedQuantity);
            Ui.numberColumn(lineTable, "Returned", PurchaseOrderLine::returnedQuantity);
            Ui.column(lineTable, "Unit cost", l -> Ui.cost(l.unitCost()));
            Ui.column(lineTable, "Line total", l -> Ui.amount(l.lineTotal()));
            lineTable.getItems().setAll(lines);

            TableView<GoodsReceipt> receiptTable = Ui.table("Nothing received yet.");
            Ui.column(receiptTable, "Receipt", GoodsReceipt::receiptNumber);
            Ui.column(receiptTable, "Date", r -> Ui.dateTime(r.receivedAt()));
            Ui.column(receiptTable, "By", GoodsReceipt::receivedBy);
            Ui.numberColumn(receiptTable, "Units", GoodsReceipt::totalUnits);
            Ui.column(receiptTable, "Value", r -> Ui.amount(r.totalCost()));
            receiptTable.getItems().setAll(receipts);

            TableView<SupplierInvoice> invoiceTable = Ui.table("No supplier invoice recorded.");
            Ui.column(invoiceTable, "Reference", SupplierInvoice::reference);
            Ui.column(invoiceTable, "Date", i -> Ui.date(i.invoiceDate()));
            Ui.column(invoiceTable, "Amount", i -> Ui.amount(i.amount()));
            invoiceTable.getItems().setAll(invoices);

            for (TableView<?> table : List.of(lineTable, receiptTable, invoiceTable)) {
                table.setPrefHeight(160);
            }
            Label summary = new Label(order.supplierName() + " → " + order.warehouseName() + " · " + order.status().label()
                    + " · ordered " + Ui.date(order.orderDate()) + " · expected " + Ui.date(order.expectedDate())
                    + (order.notes() == null ? "" : "\nNotes: " + order.notes()));
            summary.setWrapText(true);
            Dialog<Void> dialog = new Dialog<>();
            dialog.setTitle("Purchase order " + order.orderNumber());
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.getDialogPane().setContent(new VBox(8, summary, section("Lines"), lineTable, section("Goods receipts"),
                    receiptTable, section("Supplier invoices"), invoiceTable));
            dialog.getDialogPane().setPrefWidth(820);
            dialog.setResizable(true);
            dialog.showAndWait();
        });
    }

    static Optional<SupplierInvoiceInput> recordInvoice(List<Supplier> suppliers, List<PurchaseOrder> orders,
                                                        PurchaseOrder preselected) {
        ComboBox<Supplier> supplier = Ui.combo("Supplier", Supplier::name);
        supplier.getItems().setAll(suppliers);
        ComboBox<PurchaseOrder> order = Ui.combo("Linked order (optional)",
                o -> o.orderNumber() + " — " + o.status().label() + " — " + Ui.amount(o.totalAmount()));
        Runnable filterOrders = () -> order.getItems().setAll(orders.stream()
                .filter(o -> supplier.getValue() != null && o.supplierId() == supplier.getValue().id())
                .filter(o -> o.status() != PurchaseOrderStatus.DRAFT && o.status() != PurchaseOrderStatus.CANCELLED)
                .toList());
        supplier.setOnAction(event -> {
            order.setValue(null);
            filterOrders.run();
        });
        Button noOrder = Ui.button("No linked order", () -> order.setValue(null));
        TextField reference = Ui.field("Supplier's invoice number");
        DatePicker date = new DatePicker(LocalDate.now());
        TextField amount = Ui.field("Amount");
        if (preselected != null) {
            suppliers.stream().filter(s -> s.id() == preselected.supplierId()).findFirst().ifPresent(supplier::setValue);
            filterOrders.run();
            order.getItems().stream().filter(o -> o.id() == preselected.id()).findFirst().ifPresent(order::setValue);
            amount.setText(Ui.amount(preselected.totalAmount()));
        }
        GridPane grid = form();
        grid.addRow(0, new Label("Supplier"), supplier);
        grid.addRow(1, new Label("Order"), order, noOrder);
        grid.addRow(2, new Label("Reference"), reference);
        grid.addRow(3, new Label("Invoice date"), date);
        grid.addRow(4, new Label("Amount"), amount);
        Dialog<SupplierInvoiceInput> dialog = new Dialog<>();
        dialog.setTitle("Record supplier invoice");
        ButtonType save = new ButtonType("Record invoice", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, save);
        dialog.getDialogPane().setContent(grid);
        SupplierInvoiceInput[] result = new SupplierInvoiceInput[1];
        dialog.getDialogPane().lookupButton(save).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                result[0] = new SupplierInvoiceInput(supplier.getValue() == null ? null : supplier.getValue().id(),
                        order.getValue() == null ? null : order.getValue().id(), reference.getText(), date.getValue(),
                        Ui.parseAmount(amount.getText(), "Amount", true));
            } catch (IllegalArgumentException exception) {
                event.consume();
                Ui.error(exception.getMessage());
            }
        });
        dialog.setResultConverter(button -> button == save ? result[0] : null);
        return dialog.showAndWait();
    }

    static GridPane form() {
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(6));
        return grid;
    }

    private static Node section(String title) {
        Label label = new Label(title);
        label.getStyleClass().add("field-label");
        return label;
    }
}
