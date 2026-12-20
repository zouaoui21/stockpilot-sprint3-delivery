package com.stockpilot.controller;

import com.stockpilot.model.Stocktake;
import com.stockpilot.model.StocktakeLine;
import com.stockpilot.model.StocktakeStatus;
import com.stockpilot.model.Warehouse;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.ReferenceDataService;
import com.stockpilot.service.StocktakeCount;
import com.stockpilot.service.StocktakeService;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Periodic stocktakes (F20) whose finalization creates adjustment movements (F21). */
public final class StocktakeWorkspace {
    private final StocktakeService service;
    private final ReferenceDataService referenceData;
    private final SessionContext session;
    private final VBox root;
    private final TableView<Stocktake> table = Ui.table("No stocktakes yet.");
    private final TextField search = Ui.search("Search stocktake or warehouse", this::refresh);
    private final Label status = Ui.status();

    public StocktakeWorkspace(StocktakeService service, ReferenceDataService referenceData, SessionContext session) {
        this.service = service;
        this.referenceData = referenceData;
        this.session = session;
        Ui.column(table, "Stocktake", Stocktake::stocktakeNumber);
        Ui.column(table, "Warehouse", Stocktake::warehouseName);
        Ui.column(table, "Status", s -> s.status().toString());
        Ui.column(table, "Counted", s -> s.countedLines() + " / " + s.lineCount());
        Ui.numberColumn(table, "Adjusted lines", Stocktake::adjustedLines);
        Ui.column(table, "Started", s -> Ui.dateTime(s.startedAt()));
        Ui.column(table, "Started by", Stocktake::startedBy);
        Ui.column(table, "Finalized", s -> Ui.dateTime(s.finalizedAt()));
        Ui.column(table, "Notes", s -> Ui.text(s.notes()));
        table.setRowFactory(view -> {
            TableRow<Stocktake> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    open();
                }
            });
            return row;
        });
        Button start = Ui.visibleIf(Ui.primary("Start stocktake", this::start), session.hasPermission("STOCKTAKE_CREATE"));
        root = Ui.workspace(Ui.header("Stocktakes",
                        "Count a warehouse, enter the counted quantities, then finalize. Finalizing compares each count "
                                + "with the system quantity at that moment and records adjustment movements."),
                Ui.toolbar(search, Ui.button("Search", this::refresh), Ui.button("Open count sheet", this::open), start),
                table, status);
        refresh();
    }

    public Node node() {
        return root;
    }

    private void refresh() {
        Ui.run(status, "Loading stocktakes...", () -> service.stocktakes(search.getText()), list -> {
            table.getItems().setAll(list);
            status.setText(list.size() + " stocktake(s); "
                    + list.stream().filter(s -> s.status() == StocktakeStatus.IN_PROGRESS).count() + " in progress.");
        });
    }

    private void start() {
        Ui.run(status, "Loading warehouses...", () -> referenceData.warehouses("", false), warehouses -> {
            ComboBox<Warehouse> warehouse = Ui.combo("Warehouse to count", w -> w.code() + " — " + w.name());
            warehouse.getItems().setAll(warehouses);
            TextField notes = Ui.field("Notes (optional)");
            GridPane grid = PurchasingDialogs.form();
            grid.addRow(0, new Label("Warehouse"), warehouse);
            grid.addRow(1, new Label("Notes"), notes);
            Dialog<ButtonType> dialog = new Dialog<>();
            dialog.setTitle("Start stocktake");
            dialog.setHeaderText("Expected quantities are captured now. Avoid stock movements in this warehouse "
                    + "while counting.");
            dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, ButtonType.OK);
            dialog.getDialogPane().setContent(grid);
            dialog.showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> Ui.run(status,
                    "Starting stocktake...", () -> service.start(warehouse.getValue() == null ? null
                            : warehouse.getValue().id(), notes.getText()), id -> {
                        status.setText("Stocktake " + id.number() + " started.");
                        refresh();
                    }));
        });
    }

    /** Editable row of the count sheet. */
    private static final class CountRow {
        final StocktakeLine line;
        final StringProperty counted;

        CountRow(StocktakeLine line) {
            this.line = line;
            this.counted = new SimpleStringProperty(line.countedQuantity() == null ? "" : line.countedQuantity().toString());
        }

        Integer countedValue() {
            String text = counted.get() == null ? "" : counted.get().trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                return Integer.valueOf(text);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("The count for " + line.sku() + " must be a whole number.");
            }
        }
    }

    private void open() {
        Stocktake stocktake = table.getSelectionModel().getSelectedItem();
        if (stocktake == null) {
            Ui.info("Select a stocktake first.");
            return;
        }
        Ui.run(status, "Loading count sheet...", () -> service.lines(stocktake.id()), lines -> countSheet(stocktake, lines));
    }

    private void countSheet(Stocktake stocktake, List<StocktakeLine> lines) {
        boolean editable = stocktake.status() == StocktakeStatus.IN_PROGRESS && session.hasPermission("STOCKTAKE_CREATE");
        TableView<CountRow> sheet = Ui.table("No lines.");
        sheet.setEditable(editable);
        Ui.column(sheet, "SKU", r -> r.line.sku());
        Ui.column(sheet, "Product", r -> r.line.productName());
        Ui.numberColumn(sheet, "Expected", r -> r.line.expectedQuantity());
        TableColumn<CountRow, String> counted = new TableColumn<>(editable ? "Counted (edit)" : "Counted");
        counted.setCellValueFactory(cell -> cell.getValue().counted);
        counted.setCellFactory(TextFieldTableCell.forTableColumn());
        counted.setOnEditCommit(event -> {
            event.getRowValue().counted.set(event.getNewValue());
            sheet.refresh();
        });
        counted.setEditable(editable);
        sheet.getColumns().add(counted);
        Ui.column(sheet, "Difference vs expected", r -> {
            try {
                Integer value = r.countedValue();
                return value == null ? "—" : String.format("%+d", value - r.line.expectedQuantity());
            } catch (IllegalArgumentException exception) {
                return "?";
            }
        });
        if (stocktake.status() == StocktakeStatus.FINALIZED) {
            Ui.column(sheet, "System at finalization", r -> r.line.finalSystemQuantity() == null ? "—"
                    : r.line.finalSystemQuantity().toString());
            Ui.column(sheet, "Adjustment", r -> r.line.adjustmentQuantity() == null ? "—"
                    : String.format("%+d", r.line.adjustmentQuantity()));
        }
        List<CountRow> rows = lines.stream().map(CountRow::new).toList();
        sheet.getItems().setAll(rows);
        sheet.setPrefSize(820, 420);

        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Stocktake " + stocktake.stocktakeNumber() + " — " + stocktake.warehouseName());
        dialog.setHeaderText(editable ? "Double-click a Counted cell, type the quantity and press Enter. "
                + "Leave a cell empty for products you did not count." : stocktake.status().toString());
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        Label sheetStatus = Ui.status();
        Button save = Ui.visibleIf(Ui.button("Save counts", () -> saveCounts(stocktake, rows, sheetStatus, null)), editable);
        Button finalizeButton = Ui.visibleIf(Ui.primary("Save and finalize…", () -> saveCounts(stocktake, rows,
                sheetStatus, () -> finalizeStocktake(stocktake, dialog))),
                editable && session.hasPermission("STOCK_ADJUST"));
        Button cancel = Ui.visibleIf(Ui.button("Cancel stocktake", () -> {
            if (Ui.confirm("Cancel stocktake " + stocktake.stocktakeNumber() + "? No stock will change.")) {
                Ui.runAction(sheetStatus, "Cancelling...", () -> service.cancel(stocktake.id()), () -> {
                    dialog.close();
                    refresh();
                });
            }
        }), editable);
        dialog.getDialogPane().setContent(new VBox(10, sheet, Ui.actions(save, finalizeButton, cancel), sheetStatus));
        dialog.setResizable(true);
        dialog.showAndWait();
        refresh();
    }

    private void saveCounts(Stocktake stocktake, List<CountRow> rows, Label sheetStatus, Runnable then) {
        List<StocktakeCount> counts = new ArrayList<>();
        try {
            for (CountRow row : rows) {
                Integer value = row.countedValue();
                if (!Objects.equals(value, row.line.countedQuantity()) || then != null) {
                    counts.add(new StocktakeCount(row.line.id(), value));
                }
            }
        } catch (IllegalArgumentException exception) {
            Ui.error(exception.getMessage());
            return;
        }
        Ui.runAction(sheetStatus, "Saving counts...", () -> service.saveCounts(stocktake.id(), counts), () -> {
            sheetStatus.setText(counts.size() + " count(s) saved.");
            if (then != null) {
                then.run();
            }
        });
    }

    private void finalizeStocktake(Stocktake stocktake, Dialog<Void> dialog) {
        if (!Ui.confirm("Finalize " + stocktake.stocktakeNumber() + "? Adjustment movements will be recorded for "
                + "every counted difference and the stocktake can no longer be changed.")) {
            return;
        }
        Ui.run(status, "Finalizing...", () -> service.finalizeStocktake(stocktake.id()), result -> {
            dialog.close();
            Ui.info(result.stocktakeNumber() + " finalized: " + result.countedLines() + " counted line(s), "
                    + result.adjustedLines() + " adjusted, net change " + String.format("%+d", result.netChange()) + " unit(s).");
            refresh();
        });
    }
}
