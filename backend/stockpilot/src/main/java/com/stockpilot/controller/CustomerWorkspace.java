package com.stockpilot.controller;

import com.stockpilot.model.Customer;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.CustomerInput;
import com.stockpilot.service.SalesService;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

/** Customers who can be linked to sales (F07). Customers are deactivated, never deleted, to keep sales history. */
public final class CustomerWorkspace {
    private final SalesService service;
    private final SessionContext session;
    private final VBox root;
    private final TableView<Customer> table = Ui.table("No customers found.");
    private final TextField search = Ui.search("Search name, email or phone", this::refresh);
    private final CheckBox includeInactive = new CheckBox("Show inactive customers");
    private final Label status = Ui.status();

    public CustomerWorkspace(SalesService service, SessionContext session) {
        this.service = service;
        this.session = session;
        includeInactive.setOnAction(event -> refresh());
        Ui.column(table, "Name", Customer::name);
        Ui.column(table, "Email", c -> Ui.text(c.email()));
        Ui.column(table, "Phone", c -> Ui.text(c.phone()));
        Ui.column(table, "Address", c -> Ui.text(c.address()));
        Ui.column(table, "Status", c -> c.active() ? "Active" : "Inactive");
        Button create = Ui.visibleIf(Ui.primary("New customer", () -> edit(null)), session.hasPermission("CUSTOMER_CREATE"));
        Button edit = Ui.visibleIf(Ui.button("Edit", () -> edit(table.getSelectionModel().getSelectedItem())),
                session.hasPermission("CUSTOMER_EDIT"));
        Button toggle = Ui.visibleIf(Ui.button("Deactivate / reactivate", this::toggle), session.hasPermission("CUSTOMER_EDIT"));
        root = Ui.workspace(Ui.header("Customers", "Customers can be linked to sales. A counter sale does not need one."),
                Ui.toolbar(search, Ui.button("Search", this::refresh), includeInactive, create, edit, toggle), table, status);
        refresh();
    }

    public Node node() {
        return root;
    }

    private void refresh() {
        Ui.run(status, "Loading customers...", () -> service.customers(search.getText(), includeInactive.isSelected()), list -> {
            table.getItems().setAll(list);
            status.setText(list.size() + " customer(s).");
        });
    }

    private void edit(Customer customer) {
        if (customer == null && !session.hasPermission("CUSTOMER_CREATE")) {
            Ui.info("Select a customer first.");
            return;
        }
        TextField name = Ui.field("Customer name");
        TextField email = Ui.field("Email (optional)");
        TextField phone = Ui.field("Phone (optional)");
        TextField address = Ui.field("Address (optional)");
        if (customer != null) {
            name.setText(customer.name());
            email.setText(customer.email() == null ? "" : customer.email());
            phone.setText(customer.phone() == null ? "" : customer.phone());
            address.setText(customer.address() == null ? "" : customer.address());
        }
        GridPane grid = PurchasingDialogs.form();
        grid.addRow(0, new Label("Name"), name);
        grid.addRow(1, new Label("Email"), email);
        grid.addRow(2, new Label("Phone"), phone);
        grid.addRow(3, new Label("Address"), address);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(customer == null ? "New customer" : "Edit customer");
        ButtonType save = new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, save);
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().lookupButton(save).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                service.saveCustomer(customer == null ? null : customer.id(),
                        new CustomerInput(name.getText(), email.getText(), phone.getText(), address.getText()));
            } catch (RuntimeException exception) {
                event.consume();
                Ui.error(exception.getMessage());
            }
        });
        dialog.showAndWait().filter(button -> button == save).ifPresent(button -> refresh());
    }

    private void toggle() {
        Customer customer = table.getSelectionModel().getSelectedItem();
        if (customer == null) {
            Ui.info("Select a customer first.");
            return;
        }
        String action = customer.active() ? "Deactivate" : "Reactivate";
        if (Ui.confirm(action + " " + customer.name() + "?")) {
            Ui.runAction(status, "Updating customer...", () -> service.setCustomerActive(customer.id(), !customer.active()),
                    this::refresh);
        }
    }
}
