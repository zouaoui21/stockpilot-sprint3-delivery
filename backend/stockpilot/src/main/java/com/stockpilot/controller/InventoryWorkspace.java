package com.stockpilot.controller;

import com.stockpilot.model.StockLevel;
import com.stockpilot.model.Warehouse;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.ReferenceDataService;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.util.List;

/** Stock lookup by product and warehouse (F09) with minimum thresholds for low-stock alerts (F19). */
public final class InventoryWorkspace {
    private final InventoryService inventory;
    private final ReferenceDataService referenceData;
    private final VBox root;
    private final TableView<StockLevel> table = Ui.table("No stock positions found.");
    private final TextField search = Ui.search("Search SKU, barcode or product", this::refresh);
    private final ComboBox<Warehouse> warehouse = Ui.combo("All warehouses", w -> w.code() + " — " + w.name());
    private final CheckBox lowOnly = new CheckBox("Low stock only");
    private final Label status = Ui.status();

    public InventoryWorkspace(InventoryService inventory, ReferenceDataService referenceData, SessionContext session) {
        this.inventory = inventory;
        this.referenceData = referenceData;
        warehouse.setPrefWidth(220);
        warehouse.setOnAction(event -> refresh());
        lowOnly.setOnAction(event -> refresh());
        Button threshold = Ui.visibleIf(Ui.button("Set minimum threshold…", this::editThreshold),
                session.hasPermission("STOCK_THRESHOLD_EDIT"));
        Button clear = Ui.button("Show all warehouses", () -> warehouse.setValue(null));

        Ui.column(table, "SKU", StockLevel::sku);
        Ui.column(table, "Product", StockLevel::productName);
        Ui.column(table, "Warehouse", StockLevel::warehouseCode);
        Ui.numberColumn(table, "Quantity", StockLevel::quantity);
        Ui.numberColumn(table, "Minimum", StockLevel::minimumQuantity);
        Ui.column(table, "Avg. cost", level -> Ui.cost(level.averageCost()));
        Ui.column(table, "Stock value", level -> Ui.amount(level.stockValue()));
        Ui.numberColumn(table, "Total (all warehouses)", StockLevel::productTotal);
        Ui.column(table, "Status", StockLevel::status);
        table.setRowFactory(view -> new TableRow<>() {
            @Override
            protected void updateItem(StockLevel item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("stock-low", "stock-out");
                if (!empty && item != null && item.low()) {
                    getStyleClass().add(item.quantity() == 0 ? "stock-out" : "stock-low");
                }
            }
        });

        root = Ui.workspace(
                Ui.header("Inventory", "Quantity of each product in each warehouse, its average cost and the "
                        + "minimum threshold that triggers a low-stock alert."),
                Ui.toolbar(search, Ui.button("Search", this::refresh)),
                Ui.toolbar(warehouse, clear, lowOnly),
                table, Ui.actions(threshold), status);
        loadWarehouses();
        refresh();
    }

    public Node node() {
        return root;
    }

    private void loadWarehouses() {
        Ui.run(null, "", () -> referenceData.warehouses("", false), list -> warehouse.getItems().setAll(list));
    }

    private void refresh() {
        Long warehouseId = warehouse.getValue() == null ? null : warehouse.getValue().id();
        Ui.run(status, "Loading stock...", () -> inventory.stockLevels(search.getText(), warehouseId, lowOnly.isSelected()),
                this::show);
    }

    private void show(List<StockLevel> levels) {
        table.getItems().setAll(levels);
        long low = levels.stream().filter(StockLevel::low).count();
        status.setText(levels.size() + " position(s); " + low + " at or below the minimum threshold."
                + (warehouse.getValue() == null ? " Choose a warehouse to see every product, including those not stocked there yet." : ""));
    }

    private void editThreshold() {
        StockLevel selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Ui.info("Select a stock position first.");
            return;
        }
        TextInputDialog dialog = new TextInputDialog(String.valueOf(selected.minimumQuantity()));
        dialog.setTitle("Minimum threshold");
        dialog.setHeaderText(selected.sku() + " — " + selected.productName() + " in " + selected.warehouseCode());
        dialog.setContentText("Alert when quantity is at or below:");
        dialog.showAndWait().ifPresent(text -> {
            try {
                int minimum = Ui.parseQuantity(text, "The minimum threshold");
                Ui.runAction(status, "Saving threshold...",
                        () -> inventory.setMinimumQuantity(selected.productId(), selected.warehouseId(), minimum),
                        this::refresh);
            } catch (IllegalArgumentException exception) {
                Ui.error(exception.getMessage());
            }
        });
    }
}
