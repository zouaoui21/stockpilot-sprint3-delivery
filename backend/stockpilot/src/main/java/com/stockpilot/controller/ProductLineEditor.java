package com.stockpilot.controller;

import com.stockpilot.model.Product;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.List;

/** Reusable editor for "product + quantity (+ unit cost)" lines, used by purchase orders and transfers. */
final class ProductLineEditor {
    record Row(Product product, int quantity, BigDecimal unitCost) {
        BigDecimal lineTotal() {
            return unitCost == null ? null : unitCost.multiply(BigDecimal.valueOf(quantity));
        }
    }

    private final boolean withCost;
    private final ComboBox<Product> product = Ui.combo("Select product", p -> p.sku() + " — " + p.name());
    private final TextField quantity = Ui.field("Quantity");
    private final TextField cost = Ui.field("Unit cost");
    private final TableView<Row> table = Ui.table("No lines yet. Choose a product and a quantity, then click Add line.");
    private final Label total = new Label();
    private final VBox root;

    ProductLineEditor(List<Product> products, boolean withCost) {
        this.withCost = withCost;
        product.getItems().setAll(products);
        product.setPrefWidth(320);
        quantity.setPrefColumnCount(6);
        cost.setPrefColumnCount(8);
        Button add = Ui.button("Add line", this::addLine);
        Button remove = Ui.button("Remove selected line", () -> {
            Row selected = table.getSelectionModel().getSelectedItem();
            if (selected != null) {
                table.getItems().remove(selected);
                updateTotal();
            }
        });
        HBox entry = withCost ? new HBox(8, product, quantity, cost, add) : new HBox(8, product, quantity, add);
        HBox.setHgrow(product, Priority.ALWAYS);
        Ui.column(table, "SKU", r -> r.product().sku());
        Ui.column(table, "Product", r -> r.product().name());
        Ui.numberColumn(table, "Quantity", Row::quantity);
        if (withCost) {
            Ui.column(table, "Unit cost", r -> Ui.cost(r.unitCost()));
            Ui.column(table, "Line total", r -> Ui.amount(r.lineTotal()));
        }
        table.setPrefHeight(220);
        total.getStyleClass().add("text-secondary");
        root = new VBox(8, entry, table, new HBox(12, remove, total));
        updateTotal();
    }

    Node node() {
        return root;
    }

    List<Row> rows() {
        return List.copyOf(table.getItems());
    }

    void setRows(List<Row> rows) {
        table.getItems().setAll(rows);
        updateTotal();
    }

    private void addLine() {
        try {
            Product selected = product.getValue();
            if (selected == null) {
                throw new IllegalArgumentException("Choose a product.");
            }
            int qty = Ui.parseQuantity(quantity.getText(), "Quantity");
            if (qty <= 0) {
                throw new IllegalArgumentException("Enter a quantity greater than zero.");
            }
            BigDecimal unitCost = withCost ? Ui.parseAmount(cost.getText(), "Unit cost", true) : null;
            table.getItems().removeIf(row -> row.product().id() == selected.id());
            table.getItems().add(new Row(selected, qty, unitCost));
            product.setValue(null);
            quantity.clear();
            cost.clear();
            updateTotal();
        } catch (IllegalArgumentException exception) {
            Ui.error(exception.getMessage());
        }
    }

    private void updateTotal() {
        int units = table.getItems().stream().mapToInt(Row::quantity).sum();
        String text = table.getItems().size() + " line(s), " + units + " unit(s)";
        if (withCost) {
            BigDecimal sum = table.getItems().stream().map(Row::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            text += " — total " + Ui.amount(sum);
        }
        total.setText(text);
    }
}
