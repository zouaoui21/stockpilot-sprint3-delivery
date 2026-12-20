package com.stockpilot.controller;

import com.stockpilot.model.MovementType;
import com.stockpilot.model.StockMovement;
import com.stockpilot.model.Warehouse;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.MovementFilter;
import com.stockpilot.service.ReferenceDataService;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.time.LocalDate;

/** Read-only, filterable history of every stock movement (F10, F23). Movements can never be edited. */
public final class MovementHistoryWorkspace {
    private final InventoryService inventory;
    private final VBox root;
    private final TableView<StockMovement> table = Ui.table("No movements match these filters.");
    private final DatePicker from = new DatePicker(LocalDate.now().minusDays(30));
    private final DatePicker to = new DatePicker(LocalDate.now());
    private final TextField product = Ui.search("SKU or product", this::refresh);
    private final TextField user = Ui.search("User", this::refresh);
    private final ComboBox<Warehouse> warehouse = Ui.combo("All warehouses", w -> w.code());
    private final ComboBox<MovementType> type = Ui.combo("All types", MovementType::label);
    private final Label status = Ui.status();

    public MovementHistoryWorkspace(InventoryService inventory, ReferenceDataService referenceData) {
        this.inventory = inventory;
        from.setPromptText("From");
        to.setPromptText("To");
        from.setPrefWidth(130);
        to.setPrefWidth(130);
        type.getItems().setAll(MovementType.values());
        Button clear = Ui.button("Clear filters", () -> {
            from.setValue(null);
            to.setValue(null);
            product.clear();
            user.clear();
            warehouse.setValue(null);
            type.setValue(null);
            refresh();
        });

        table.getColumns().add(dateColumn());
        Ui.column(table, "Type", m -> m.type().label());
        Ui.column(table, "SKU", StockMovement::sku);
        Ui.column(table, "Product", StockMovement::productName);
        Ui.column(table, "Warehouse", StockMovement::warehouseCode);
        Ui.numberColumn(table, "Change", StockMovement::quantityChange);
        Ui.numberColumn(table, "Qty after", StockMovement::quantityAfter);
        Ui.column(table, "Unit cost", m -> Ui.cost(m.unitCost()));
        Ui.column(table, "Reference", StockMovement::referenceCode);
        Ui.column(table, "User", StockMovement::username);
        Ui.column(table, "Reason", m -> Ui.text(m.reason()));

        warehouse.setPrefWidth(160);
        type.setPrefWidth(180);
        VBox filters = new VBox(8,
                Ui.toolbar(new Label("From"), from, new Label("To"), to, warehouse, type),
                Ui.toolbar(product, user, Ui.primary("Apply filters", this::refresh), clear));
        root = Ui.workspace(Ui.header("Stock movements",
                "Every receipt, sale, transfer, return and adjustment with its date, user, quantity and business "
                        + "reference. The 500 most recent matching movements are shown."), filters, table, status);
        Ui.run(null, "", () -> referenceData.warehouses("", true), list -> warehouse.getItems().setAll(list));
        refresh();
    }

    public Node node() {
        return root;
    }

    private TableColumn<StockMovement, String> dateColumn() {
        TableColumn<StockMovement, String> column = new TableColumn<>("Date");
        column.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(Ui.dateTime(c.getValue().createdAt())));
        column.setPrefWidth(130);
        return column;
    }

    private void refresh() {
        MovementFilter filter = new MovementFilter(from.getValue(), to.getValue(), product.getText(),
                warehouse.getValue() == null ? null : warehouse.getValue().id(), type.getValue(), user.getText());
        Ui.run(status, "Loading movements...", () -> inventory.movements(filter), movements -> {
            table.getItems().setAll(movements);
            status.setText(movements.size() + " movement(s).");
        });
    }
}
