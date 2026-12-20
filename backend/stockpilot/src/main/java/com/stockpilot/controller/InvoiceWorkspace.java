package com.stockpilot.controller;

import com.stockpilot.model.SalesInvoice;
import com.stockpilot.service.SalesService;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

/** Sales invoices generated automatically by completed sales (F16). Invoices are read-only. */
public final class InvoiceWorkspace {
    private final SalesService service;
    private final VBox root;
    private final TableView<SalesInvoice> table = Ui.table("No invoices issued yet.");
    private final TextField search = Ui.search("Search invoice, sale or customer", this::refresh);
    private final Label status = Ui.status();

    public InvoiceWorkspace(SalesService service) {
        this.service = service;
        Ui.column(table, "Invoice", SalesInvoice::invoiceNumber);
        Ui.column(table, "Sale", SalesInvoice::saleNumber);
        Ui.column(table, "Issued", i -> Ui.dateTime(i.issuedAt()));
        Ui.column(table, "Customer", i -> i.customerName() == null ? "Counter sale" : i.customerName());
        Ui.column(table, "Warehouse", SalesInvoice::warehouseName);
        Ui.column(table, "Total", i -> Ui.amount(i.totalAmount()));
        Ui.column(table, "Sold by", SalesInvoice::soldBy);
        table.setRowFactory(view -> {
            TableRow<SalesInvoice> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    open();
                }
            });
            return row;
        });
        root = Ui.workspace(Ui.header("Invoices", "Simple sales invoices with number, date and total. "
                        + "Double-click an invoice to view or print it."),
                Ui.toolbar(search, Ui.button("Search", this::refresh), Ui.primary("View invoice", this::open)),
                table, status);
        refresh();
    }

    public Node node() {
        return root;
    }

    private void refresh() {
        Ui.run(status, "Loading invoices...", () -> service.invoices(search.getText()), list -> {
            table.getItems().setAll(list);
            status.setText(list.size() + " invoice(s).");
        });
    }

    private void open() {
        SalesInvoice invoice = table.getSelectionModel().getSelectedItem();
        if (invoice == null) {
            Ui.info("Select an invoice first.");
            return;
        }
        Ui.run(status, "Loading invoice...", () -> service.invoiceDocument(invoice.saleId()), InvoiceViewer::show);
    }
}
