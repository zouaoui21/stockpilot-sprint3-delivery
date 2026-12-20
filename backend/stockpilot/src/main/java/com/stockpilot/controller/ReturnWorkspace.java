package com.stockpilot.controller;

import com.stockpilot.model.*;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.*;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;

/**
 * Customer returns linked to the original sale (F17) and supplier returns linked to a received order (F18).
 * Supplier returns only decrease stock when they are confirmed as dispatched.
 */
public final class ReturnWorkspace {
    private final ReturnService returns;
    private final SalesService sales;
    private final PurchaseOrderService purchasing;
    private final SessionContext session;
    private final VBox root;
    private final TableView<CustomerReturn> customerTable = Ui.table("No customer returns.");
    private final TableView<SupplierReturn> supplierTable = Ui.table("No supplier returns.");
    private final TextField customerSearch = Ui.search("Search return, sale or invoice", this::refreshCustomer);
    private final TextField supplierSearch = Ui.search("Search return, order or supplier", this::refreshSupplier);
    private final Button dispatch = Ui.primary("Confirm dispatched", this::dispatch);
    private final Button cancelReturn = Ui.button("Cancel return", this::cancelSupplierReturn);
    private final Label status = Ui.status();

    public ReturnWorkspace(ReturnService returns, SalesService sales, PurchaseOrderService purchasing,
                           SessionContext session) {
        this.returns = returns;
        this.sales = sales;
        this.purchasing = purchasing;
        this.session = session;

        Ui.column(customerTable, "Return", CustomerReturn::returnNumber);
        Ui.column(customerTable, "Sale", CustomerReturn::saleNumber);
        Ui.column(customerTable, "Invoice", r -> Ui.text(r.invoiceNumber()));
        Ui.column(customerTable, "Date", r -> Ui.dateTime(r.createdAt()));
        Ui.column(customerTable, "Units", r -> r.totalUnits() + " (" + r.restockedUnits() + " restocked)");
        Ui.column(customerTable, "Refund", r -> Ui.amount(r.refundAmount()));
        Ui.column(customerTable, "Reason", CustomerReturn::reason);
        Ui.column(customerTable, "By", CustomerReturn::createdBy);

        Ui.column(supplierTable, "Return", SupplierReturn::returnNumber);
        Ui.column(supplierTable, "Order", SupplierReturn::orderNumber);
        Ui.column(supplierTable, "Supplier", SupplierReturn::supplierName);
        Ui.column(supplierTable, "Warehouse", SupplierReturn::warehouseName);
        Ui.column(supplierTable, "Status", r -> r.status().toString());
        Ui.numberColumn(supplierTable, "Units", SupplierReturn::totalUnits);
        Ui.column(supplierTable, "Created", r -> Ui.dateTime(r.createdAt()));
        Ui.column(supplierTable, "Dispatched", r -> Ui.dateTime(r.dispatchedAt()));
        Ui.column(supplierTable, "Reason", SupplierReturn::reason);
        supplierTable.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> {
            boolean pending = selected != null && selected.status() == SupplierReturnStatus.PENDING;
            dispatch.setDisable(!pending);
            cancelReturn.setDisable(!pending);
        });
        dispatch.setDisable(true);
        cancelReturn.setDisable(true);
        boolean manageSupplier = session.hasPermission("SUPPLIER_RETURN_MANAGE");
        Ui.visibleIf(dispatch, manageSupplier);
        Ui.visibleIf(cancelReturn, manageSupplier);

        Button newCustomer = Ui.visibleIf(Ui.primary("New customer return…", this::newCustomerReturn),
                session.hasPermission("CUSTOMER_RETURN_CREATE") && session.hasPermission("SALE_VIEW"));
        Button newSupplier = Ui.visibleIf(Ui.primary("New supplier return…", this::newSupplierReturn),
                manageSupplier && session.hasPermission("PURCHASE_ORDER_VIEW"));
        VBox customerTab = Ui.workspace(Ui.toolbar(customerSearch, Ui.button("Search", this::refreshCustomer),
                Ui.button("View lines", this::customerLines), newCustomer), customerTable);
        VBox supplierTab = Ui.workspace(Ui.toolbar(supplierSearch, Ui.button("Search", this::refreshSupplier),
                Ui.button("View lines", this::supplierLines), newSupplier), supplierTable,
                Ui.actions(dispatch, cancelReturn));
        TabPane tabs = new TabPane(new Tab("Customer returns", customerTab), new Tab("Supplier returns", supplierTab));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getSelectionModel().selectedIndexProperty().addListener((obs, old, index) -> {
            if (index.intValue() == 1) {
                refreshSupplier();
            } else {
                refreshCustomer();
            }
        });
        root = Ui.workspace(Ui.header("Returns",
                "Customer returns can put resellable goods back into stock. Supplier returns decrease stock when "
                        + "the goods are confirmed as dispatched."), tabs, status);
        refreshCustomer();
    }

    public Node node() {
        return root;
    }

    // -------------------------------------------------------- customer returns

    private void refreshCustomer() {
        Ui.run(status, "Loading customer returns...", () -> returns.customerReturns(customerSearch.getText()), list -> {
            customerTable.getItems().setAll(list);
            status.setText(list.size() + " customer return(s).");
        });
    }

    private void customerLines() {
        CustomerReturn selected = customerTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Ui.info("Select a return first.");
            return;
        }
        Ui.run(status, "Loading lines...", () -> returns.customerReturnLines(selected.id()), lines -> Ui.showTable(
                "Customer return " + selected.returnNumber(), "Sale " + selected.saleNumber() + " · " + selected.reason(),
                lines, List.of(Ui.col("SKU", DocumentLine::sku), Ui.col("Product", DocumentLine::productName),
                        Ui.col("Quantity", l -> String.valueOf(l.quantity())),
                        Ui.col("Refund", l -> Ui.amount(l.unitAmount())), Ui.col("Stock", DocumentLine::note))));
    }

    private void newCustomerReturn() {
        Ui.askText("New customer return", "Sale or invoice number:").ifPresent(number ->
                Ui.run(status, "Finding the sale...", () -> sales.sales(number), found -> {
                    if (found.isEmpty()) {
                        Ui.info("No sale matches \"" + number + "\".");
                        return;
                    }
                    Ui.choose("New customer return", "Choose the original sale", found,
                            s -> s.saleNumber() + " — " + Ui.text(s.invoiceNumber()) + " — " + Ui.dateTime(s.soldAt())
                                    + " — " + Ui.amount(s.totalAmount())).ifPresent(sale ->
                            Ui.run(status, "Loading sale lines...", () -> sales.saleLines(sale.id()),
                                    lines -> customerReturnDialog(sale, lines)));
                }));
    }

    private void customerReturnDialog(Sale sale, List<SaleLine> lines) {
        GridPane grid = PurchasingDialogs.form();
        String[] headers = {"SKU", "Product", "Sold", "Already returned", "Return now", "Back to stock"};
        for (int i = 0; i < headers.length; i++) {
            Label label = new Label(headers[i]);
            label.getStyleClass().add("field-label");
            grid.add(label, i, 0);
        }
        List<TextField> quantities = new ArrayList<>();
        List<CheckBox> restock = new ArrayList<>();
        int row = 1;
        for (SaleLine line : lines) {
            TextField quantity = Ui.field("0");
            quantity.setPrefColumnCount(5);
            quantity.setDisable(line.returnableQuantity() == 0);
            CheckBox resellable = new CheckBox("Resellable");
            resellable.setSelected(true);
            quantities.add(quantity);
            restock.add(resellable);
            grid.addRow(row++, new Label(line.sku()), new Label(line.productName()),
                    new Label(String.valueOf(line.quantity())), new Label(String.valueOf(line.returnedQuantity())),
                    quantity, resellable);
        }
        TextField reason = Ui.field("Reason (required)");
        Dialog<CustomerReturnInput> dialog = new Dialog<>();
        dialog.setTitle("Customer return — " + sale.saleNumber());
        dialog.setHeaderText((sale.customerName() == null ? "Counter sale" : sale.customerName()) + " · "
                + Ui.dateTime(sale.soldAt()) + " · " + sale.warehouseName());
        ButtonType confirm = new ButtonType("Record return", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, confirm);
        dialog.getDialogPane().setContent(new VBox(10, grid, reason));
        CustomerReturnInput[] result = new CustomerReturnInput[1];
        dialog.getDialogPane().lookupButton(confirm).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                List<CustomerReturnLineInput> input = new ArrayList<>();
                for (int i = 0; i < lines.size(); i++) {
                    int quantity = Ui.parseQuantity(quantities.get(i).getText(), "Quantity for " + lines.get(i).sku());
                    if (quantity != 0) {
                        input.add(new CustomerReturnLineInput(lines.get(i).id(), quantity, restock.get(i).isSelected()));
                    }
                }
                if (input.isEmpty()) {
                    throw new IllegalArgumentException("Enter a returned quantity for at least one line.");
                }
                result[0] = new CustomerReturnInput(sale.id(), reason.getText(), input);
            } catch (IllegalArgumentException exception) {
                event.consume();
                Ui.error(exception.getMessage());
            }
        });
        dialog.setResultConverter(button -> button == confirm ? result[0] : null);
        dialog.showAndWait().ifPresent(input -> Ui.run(status, "Recording return...",
                () -> returns.createCustomerReturn(input), id -> {
                    status.setText("Customer return " + id.number() + " recorded.");
                    refreshCustomer();
                }));
    }

    // -------------------------------------------------------- supplier returns

    private void refreshSupplier() {
        Ui.run(status, "Loading supplier returns...", () -> returns.supplierReturns(supplierSearch.getText()), list -> {
            supplierTable.getItems().setAll(list);
            status.setText(list.size() + " supplier return(s).");
        });
    }

    private void supplierLines() {
        SupplierReturn selected = supplierTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Ui.info("Select a return first.");
            return;
        }
        Ui.run(status, "Loading lines...", () -> returns.supplierReturnLines(selected.id()), lines -> Ui.showTable(
                "Supplier return " + selected.returnNumber(), selected.orderNumber() + " · " + selected.supplierName()
                        + " · " + selected.status(), lines,
                List.of(Ui.col("SKU", DocumentLine::sku), Ui.col("Product", DocumentLine::productName),
                        Ui.col("Quantity", l -> String.valueOf(l.quantity())), Ui.col("Unit cost", l -> Ui.cost(l.unitAmount())))));
    }

    private void newSupplierReturn() {
        Ui.run(status, "Loading received orders...", () -> returns.returnableOrders(""), orders -> {
            if (orders.isEmpty()) {
                Ui.info("No received orders can be returned.");
                return;
            }
            Ui.choose("New supplier return", "Choose the order the goods came from", orders,
                    o -> o.orderNumber() + " — " + o.supplierName() + " — " + o.warehouseName()).ifPresent(order ->
                    Ui.run(status, "Loading order lines...", () -> purchasing.lines(order.id()),
                            lines -> supplierReturnDialog(order, lines)));
        });
    }

    private void supplierReturnDialog(PurchaseOrder order, List<PurchaseOrderLine> lines) {
        GridPane grid = PurchasingDialogs.form();
        String[] headers = {"SKU", "Product", "Received", "Already returned", "Return"};
        for (int i = 0; i < headers.length; i++) {
            Label label = new Label(headers[i]);
            label.getStyleClass().add("field-label");
            grid.add(label, i, 0);
        }
        List<TextField> quantities = new ArrayList<>();
        int row = 1;
        for (PurchaseOrderLine line : lines) {
            TextField quantity = Ui.field("0");
            quantity.setPrefColumnCount(5);
            quantity.setDisable(line.returnableQuantity() == 0);
            quantities.add(quantity);
            grid.addRow(row++, new Label(line.sku()), new Label(line.productName()),
                    new Label(String.valueOf(line.receivedQuantity())), new Label(String.valueOf(line.returnedQuantity())),
                    quantity);
        }
        TextField reason = Ui.field("Reason (required)");
        Label hint = new Label("The return is created as pending. Stock decreases when you confirm it as dispatched.");
        hint.getStyleClass().add("text-secondary");
        Dialog<SupplierReturnInput> dialog = new Dialog<>();
        dialog.setTitle("Supplier return — " + order.orderNumber());
        dialog.setHeaderText(order.supplierName() + " · " + order.warehouseName());
        ButtonType confirm = new ButtonType("Create return", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, confirm);
        dialog.getDialogPane().setContent(new VBox(10, hint, grid, reason));
        SupplierReturnInput[] result = new SupplierReturnInput[1];
        dialog.getDialogPane().lookupButton(confirm).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                List<SupplierReturnLineInput> input = new ArrayList<>();
                for (int i = 0; i < lines.size(); i++) {
                    int quantity = Ui.parseQuantity(quantities.get(i).getText(), "Quantity for " + lines.get(i).sku());
                    if (quantity != 0) {
                        input.add(new SupplierReturnLineInput(lines.get(i).id(), quantity));
                    }
                }
                if (input.isEmpty()) {
                    throw new IllegalArgumentException("Enter a quantity to return for at least one line.");
                }
                result[0] = new SupplierReturnInput(order.id(), reason.getText(), input);
            } catch (IllegalArgumentException exception) {
                event.consume();
                Ui.error(exception.getMessage());
            }
        });
        dialog.setResultConverter(button -> button == confirm ? result[0] : null);
        dialog.showAndWait().ifPresent(input -> Ui.run(status, "Creating return...",
                () -> returns.createSupplierReturn(input), id -> {
                    status.setText("Supplier return " + id.number() + " created. Confirm it when the goods leave.");
                    refreshSupplier();
                }));
    }

    private void dispatch() {
        SupplierReturn selected = supplierTable.getSelectionModel().getSelectedItem();
        if (selected != null && Ui.confirm("Confirm that the goods of " + selected.returnNumber()
                + " left the warehouse? Stock will decrease.")) {
            Ui.run(status, "Dispatching...", () -> returns.dispatchSupplierReturn(selected.id()), number -> {
                status.setText(number + " dispatched; stock updated.");
                refreshSupplier();
            });
        }
    }

    private void cancelSupplierReturn() {
        SupplierReturn selected = supplierTable.getSelectionModel().getSelectedItem();
        if (selected != null && Ui.confirm("Cancel supplier return " + selected.returnNumber() + "?")) {
            Ui.runAction(status, "Cancelling...", () -> returns.cancelSupplierReturn(selected.id()), this::refreshSupplier);
        }
    }
}
