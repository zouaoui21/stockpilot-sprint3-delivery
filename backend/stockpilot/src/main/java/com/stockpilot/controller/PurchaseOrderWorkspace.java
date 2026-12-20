package com.stockpilot.controller;

import com.stockpilot.model.*;
import com.stockpilot.purchasing.state.PurchaseOrderState;
import com.stockpilot.purchasing.state.PurchaseOrderStates;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.PurchaseOrderInput;
import com.stockpilot.service.PurchaseOrderService;
import com.stockpilot.service.ReferenceDataService;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.function.Consumer;

/**
 * Supplier orders (F11, F12, F13) and supplier invoices (F14). Action buttons follow the order's State object,
 * so the screen offers exactly the transitions the service will accept.
 */
public final class PurchaseOrderWorkspace {
    private final PurchaseOrderService service;
    private final ReferenceDataService referenceData;
    private final SessionContext session;
    private final VBox root;
    private final TableView<PurchaseOrder> orders = Ui.table("No purchase orders found.");
    private final TableView<SupplierInvoice> invoices = Ui.table("No supplier invoices recorded.");
    private final TextField search = Ui.search("Search order number, supplier or warehouse", this::refresh);
    private final TextField invoiceSearch = Ui.search("Search invoice reference, supplier or order", this::refreshInvoices);
    private final ComboBox<PurchaseOrderStatus> statusFilter = Ui.combo("All statuses", PurchaseOrderStatus::label);
    private final Label status = Ui.status();
    private final Button details = Ui.button("View details", this::details);
    private final Button edit = Ui.button("Edit draft", this::edit);
    private final Button submit = Ui.button("Submit for approval", this::submitSelected);
    private final Button approve = Ui.button("Approve", this::approveSelected);
    private final Button backToDraft = Ui.button("Return to draft", this::returnSelectedToDraft);
    private final Button cancel = Ui.button("Cancel order", this::cancel);
    private final Button receive = Ui.primary("Receive goods…", this::receive);
    private final Button invoice = Ui.button("Record invoice…", this::recordInvoiceForSelection);

    public PurchaseOrderWorkspace(PurchaseOrderService service, ReferenceDataService referenceData, SessionContext session) {
        this.service = service;
        this.referenceData = referenceData;
        this.session = session;
        statusFilter.getItems().setAll(PurchaseOrderStatus.values());
        statusFilter.setPrefWidth(180);
        statusFilter.setOnAction(event -> refresh());

        Ui.column(orders, "Order", PurchaseOrder::orderNumber);
        Ui.column(orders, "Supplier", PurchaseOrder::supplierName);
        Ui.column(orders, "Warehouse", PurchaseOrder::warehouseName);
        Ui.column(orders, "Status", o -> o.status().label());
        Ui.column(orders, "Ordered on", o -> Ui.date(o.orderDate()));
        Ui.column(orders, "Expected", o -> Ui.date(o.expectedDate()));
        Ui.column(orders, "Received", o -> o.receivedUnits() + " / " + o.orderedUnits());
        Ui.column(orders, "Total", o -> Ui.amount(o.totalAmount()));
        Ui.column(orders, "Created by", PurchaseOrder::createdBy);
        orders.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> updateActions(selected));
        orders.setRowFactory(view -> {
            TableRow<PurchaseOrder> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    details();
                }
            });
            return row;
        });

        Ui.column(invoices, "Reference", SupplierInvoice::reference);
        Ui.column(invoices, "Supplier", SupplierInvoice::supplierName);
        Ui.column(invoices, "Order", i -> Ui.text(i.orderNumber()));
        Ui.column(invoices, "Invoice date", i -> Ui.date(i.invoiceDate()));
        Ui.column(invoices, "Amount", i -> Ui.amount(i.amount()));
        Ui.column(invoices, "Recorded by", SupplierInvoice::recordedBy);
        Ui.column(invoices, "Recorded at", i -> Ui.dateTime(i.recordedAt()));

        Button create = Ui.visibleIf(Ui.primary("New purchase order", this::create),
                session.hasPermission("PURCHASE_ORDER_CREATE"));
        VBox ordersTab = Ui.workspace(
                Ui.toolbar(search, Ui.button("Search", this::refresh), statusFilter, create),
                orders,
                Ui.actions(details, edit, submit, approve, backToDraft, cancel, receive, invoice));
        Button newInvoice = Ui.visibleIf(Ui.primary("Record supplier invoice…", () -> recordInvoice(null)),
                session.hasPermission("SUPPLIER_INVOICE_CREATE"));
        VBox invoicesTab = Ui.workspace(Ui.toolbar(invoiceSearch, Ui.button("Search", this::refreshInvoices), newInvoice),
                invoices);
        TabPane tabs = new TabPane(new Tab("Orders", ordersTab), new Tab("Supplier invoices", invoicesTab));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getSelectionModel().selectedIndexProperty().addListener((obs, old, index) -> {
            if (index.intValue() == 1) {
                refreshInvoices();
            }
        });
        root = Ui.workspace(Ui.header("Purchase orders",
                "Draft → submitted → approved → partially received → received. Only approved orders can be received."),
                tabs, status);
        updateActions(null);
        refresh();
    }

    public Node node() {
        return root;
    }

    private void refresh() {
        Ui.run(status, "Loading orders...", () -> service.orders(search.getText(), statusFilter.getValue()), list -> {
            orders.getItems().setAll(list);
            status.setText(list.size() + " order(s).");
            updateActions(orders.getSelectionModel().getSelectedItem());
        });
    }

    private void refreshInvoices() {
        Ui.run(status, "Loading supplier invoices...", () -> service.supplierInvoices(invoiceSearch.getText(), null), list -> {
            invoices.getItems().setAll(list);
            status.setText(list.size() + " supplier invoice(s).");
        });
    }

    private void updateActions(PurchaseOrder selected) {
        PurchaseOrderState state = selected == null ? null : PurchaseOrderStates.of(selected.status());
        PurchaseOrderStatus s = selected == null ? null : selected.status();
        details.setDisable(selected == null);
        configure(edit, "PURCHASE_ORDER_CREATE", state != null && state.isEditable());
        configure(submit, "PURCHASE_ORDER_CREATE", s == PurchaseOrderStatus.DRAFT);
        configure(approve, "PURCHASE_ORDER_APPROVE", s == PurchaseOrderStatus.SUBMITTED);
        configure(backToDraft, "PURCHASE_ORDER_APPROVE", s == PurchaseOrderStatus.SUBMITTED);
        configure(cancel, "PURCHASE_ORDER_CANCEL",
                s == PurchaseOrderStatus.DRAFT || s == PurchaseOrderStatus.SUBMITTED || s == PurchaseOrderStatus.APPROVED);
        configure(receive, "GOODS_RECEIPT_CREATE", state != null && state.canReceive());
        configure(invoice, "SUPPLIER_INVOICE_CREATE",
                s != null && s != PurchaseOrderStatus.DRAFT && s != PurchaseOrderStatus.CANCELLED);
    }

    private void configure(Button button, String permission, boolean enabled) {
        Ui.visibleIf(button, session.hasPermission(permission));
        button.setDisable(!enabled);
    }

    private PurchaseOrder selected() {
        return orders.getSelectionModel().getSelectedItem();
    }

    private void details() {
        if (selected() != null) {
            PurchasingDialogs.showDetails(service, selected());
        }
    }

    private void create() {
        withReferenceData(data -> PurchasingDialogs.editOrder("New purchase order", data.suppliers(),
                        data.warehouses(), data.products(), null, List.of())
                .ifPresent(input -> Ui.run(status, "Saving draft...", () -> service.createDraft(input), id -> {
                    status.setText("Draft " + id.number() + " saved. Submit it for approval when ready.");
                    refresh();
                })));
    }

    private void edit() {
        PurchaseOrder order = selected();
        if (order == null) {
            return;
        }
        Ui.run(status, "Loading order...", () -> service.lines(order.id()), lines -> withReferenceData(
                data -> PurchasingDialogs.editOrder("Edit " + order.orderNumber(), data.suppliers(), data.warehouses(),
                        data.products(), order, lines).ifPresent(input -> save(order, input))));
    }

    private void save(PurchaseOrder order, PurchaseOrderInput input) {
        Ui.runAction(status, "Saving draft...", () -> service.updateDraft(order.id(), input), this::refresh);
    }

    private void submitSelected() {
        transition("Submit", service::submit);
    }

    private void approveSelected() {
        transition("Approve", service::approve);
    }

    private void returnSelectedToDraft() {
        transition("Return to draft", service::returnToDraft);
    }

    private void transition(String label, Consumer<Long> action) {
        PurchaseOrder order = selected();
        if (order != null && Ui.confirm(label + " purchase order " + order.orderNumber() + "?")) {
            Ui.runAction(status, label + "...", () -> action.accept(order.id()), this::refresh);
        }
    }

    private void cancel() {
        PurchaseOrder order = selected();
        if (order == null) {
            return;
        }
        Ui.askText("Cancel " + order.orderNumber(), "Reason for cancelling:").ifPresent(reason ->
                Ui.runAction(status, "Cancelling...", () -> service.cancel(order.id(), reason), this::refresh));
    }

    private void receive() {
        PurchaseOrder order = selected();
        if (order == null) {
            return;
        }
        Ui.run(status, "Loading order lines...", () -> service.lines(order.id()), lines ->
                PurchasingDialogs.receive(order, lines).ifPresent(form ->
                        Ui.run(status, "Recording receipt...", () -> service.receive(order.id(), form.lines(), form.notes()),
                                receipt -> {
                                    status.setText("Receipt " + receipt.number() + " recorded; stock updated.");
                                    refresh();
                                })));
    }

    private void recordInvoiceForSelection() {
        recordInvoice(selected());
    }

    private void recordInvoice(PurchaseOrder preselected) {
        Ui.run(status, "Loading suppliers...", () -> new Object[]{referenceData.suppliers("", true), service.orders("", null)},
                data -> {
                    @SuppressWarnings("unchecked") List<Supplier> suppliers = (List<Supplier>) data[0];
                    @SuppressWarnings("unchecked") List<PurchaseOrder> all = (List<PurchaseOrder>) data[1];
                    PurchasingDialogs.recordInvoice(suppliers, all, preselected).ifPresent(input ->
                            Ui.run(status, "Recording invoice...", () -> service.recordSupplierInvoice(input), id -> {
                                status.setText("Supplier invoice recorded.");
                                refreshInvoices();
                            }));
                });
    }

    private record ReferenceData(List<Supplier> suppliers, List<Warehouse> warehouses, List<Product> products) {
    }

    private void withReferenceData(Consumer<ReferenceData> then) {
        Ui.run(status, "Loading suppliers, warehouses and products...", () -> new ReferenceData(
                referenceData.suppliers("", false), referenceData.warehouses("", false),
                referenceData.products("", false)), data -> {
            status.setText("");
            then.accept(data);
        });
    }
}
