package com.stockpilot.controller;

import com.stockpilot.model.DocumentLine;
import com.stockpilot.model.Product;
import com.stockpilot.model.StockTransfer;
import com.stockpilot.model.Warehouse;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.ProductQuantity;
import com.stockpilot.service.ReferenceDataService;
import com.stockpilot.service.TransferInput;
import com.stockpilot.service.TransferService;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.util.List;

/** Inter-warehouse transfers (F22): issue and receipt are recorded together in one transaction. */
public final class TransferWorkspace {
    private final TransferService service;
    private final ReferenceDataService referenceData;
    private final VBox root;
    private final TableView<StockTransfer> table = Ui.table("No transfers yet.");
    private final TextField search = Ui.search("Search transfer number or warehouse", this::refresh);
    private final Label status = Ui.status();

    public TransferWorkspace(TransferService service, ReferenceDataService referenceData, SessionContext session) {
        this.service = service;
        this.referenceData = referenceData;
        Ui.column(table, "Transfer", StockTransfer::transferNumber);
        Ui.column(table, "From", StockTransfer::sourceWarehouse);
        Ui.column(table, "To", StockTransfer::destinationWarehouse);
        Ui.numberColumn(table, "Units", StockTransfer::totalUnits);
        Ui.column(table, "Date", t -> Ui.dateTime(t.createdAt()));
        Ui.column(table, "By", StockTransfer::createdBy);
        Ui.column(table, "Notes", t -> Ui.text(t.notes()));
        Button create = Ui.visibleIf(Ui.primary("New transfer", this::create), session.hasPermission("TRANSFER_CREATE"));
        root = Ui.workspace(Ui.header("Transfers",
                        "Move stock between warehouses. Goods keep their average cost when they arrive."),
                Ui.toolbar(search, Ui.button("Search", this::refresh), Ui.button("View lines", this::lines), create),
                table, status);
        refresh();
    }

    public Node node() {
        return root;
    }

    private void refresh() {
        Ui.run(status, "Loading transfers...", () -> service.transfers(search.getText()), list -> {
            table.getItems().setAll(list);
            status.setText(list.size() + " transfer(s).");
        });
    }

    private void lines() {
        StockTransfer transfer = table.getSelectionModel().getSelectedItem();
        if (transfer == null) {
            Ui.info("Select a transfer first.");
            return;
        }
        Ui.run(status, "Loading lines...", () -> service.transferLines(transfer.id()), lines -> Ui.showTable(
                "Transfer " + transfer.transferNumber(), transfer.sourceWarehouse() + " → " + transfer.destinationWarehouse(),
                lines, List.of(Ui.col("SKU", DocumentLine::sku), Ui.col("Product", DocumentLine::productName),
                        Ui.col("Quantity", l -> String.valueOf(l.quantity())), Ui.col("Unit cost", l -> Ui.cost(l.unitAmount())))));
    }

    private void create() {
        Ui.run(status, "Loading warehouses and products...", () -> new Object[]{referenceData.warehouses("", false),
                referenceData.products("", true)}, data -> {
            @SuppressWarnings("unchecked") List<Warehouse> warehouses = (List<Warehouse>) data[0];
            @SuppressWarnings("unchecked") List<Product> products = (List<Product>) data[1];
            status.setText("");
            if (warehouses.size() < 2) {
                Ui.info("At least two active warehouses are needed for a transfer.");
                return;
            }
            showDialog(warehouses, products);
        });
    }

    private void showDialog(List<Warehouse> warehouses, List<Product> products) {
        ComboBox<Warehouse> source = Ui.combo("Source warehouse", w -> w.code() + " — " + w.name());
        ComboBox<Warehouse> destination = Ui.combo("Destination warehouse", w -> w.code() + " — " + w.name());
        source.getItems().setAll(warehouses);
        destination.getItems().setAll(warehouses);
        TextField notes = Ui.field("Reason or comment (optional)");
        ProductLineEditor lines = new ProductLineEditor(products, false);
        GridPane header = PurchasingDialogs.form();
        header.addRow(0, new Label("From"), source, new Label("To"), destination);
        header.addRow(1, new Label("Notes"), notes);
        GridPane.setColumnSpan(notes, 3);

        Dialog<TransferInput> dialog = new Dialog<>();
        dialog.setTitle("New transfer");
        ButtonType confirm = new ButtonType("Transfer stock", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, confirm);
        dialog.getDialogPane().setContent(new VBox(12, header, new Separator(), lines.node()));
        dialog.getDialogPane().setPrefWidth(780);
        dialog.getDialogPane().lookupButton(confirm).addEventFilter(ActionEvent.ACTION, event -> {
            if (lines.rows().isEmpty()) {
                event.consume();
                Ui.error("Add at least one product to transfer.");
            }
        });
        dialog.setResultConverter(button -> button != confirm ? null : new TransferInput(
                source.getValue() == null ? null : source.getValue().id(),
                destination.getValue() == null ? null : destination.getValue().id(), notes.getText(),
                lines.rows().stream().map(r -> new ProductQuantity(r.product().id(), r.quantity())).toList()));
        dialog.showAndWait().ifPresent(input -> Ui.run(status, "Transferring...", () -> service.transfer(input), id -> {
            status.setText("Transfer " + id.number() + " recorded.");
            refresh();
        }));
    }
}
