package com.stockpilot.controller;

import com.stockpilot.model.DocumentLine;
import com.stockpilot.model.GoodsReceipt;
import com.stockpilot.model.PurchaseOrder;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.PurchaseOrderService;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.stream.Stream;

/** History of goods receipts and a quick entry point to receive an approved order (F13). */
public final class GoodsReceiptWorkspace {
    private final PurchaseOrderService service;
    private final VBox root;
    private final TableView<GoodsReceipt> table = Ui.table("No goods receipts yet.");
    private final TextField search = Ui.search("Search receipt, order or supplier", this::refresh);
    private final Label status = Ui.status();

    public GoodsReceiptWorkspace(PurchaseOrderService service, SessionContext session) {
        this.service = service;
        Ui.column(table, "Receipt", GoodsReceipt::receiptNumber);
        Ui.column(table, "Order", GoodsReceipt::orderNumber);
        Ui.column(table, "Supplier", GoodsReceipt::supplierName);
        Ui.column(table, "Warehouse", GoodsReceipt::warehouseName);
        Ui.column(table, "Received at", r -> Ui.dateTime(r.receivedAt()));
        Ui.column(table, "Received by", GoodsReceipt::receivedBy);
        Ui.numberColumn(table, "Units", GoodsReceipt::totalUnits);
        Ui.column(table, "Value", r -> Ui.amount(r.totalCost()));
        Ui.column(table, "Notes", r -> Ui.text(r.notes()));
        Button receive = Ui.visibleIf(Ui.primary("Receive an order…", this::receive),
                session.hasPermission("GOODS_RECEIPT_CREATE") && session.hasPermission("PURCHASE_ORDER_VIEW"));
        root = Ui.workspace(Ui.header("Goods receipts",
                        "Each delivery creates a receipt. Partial deliveries accumulate until the order is fully received."),
                Ui.toolbar(search, Ui.button("Search", this::refresh), Ui.button("View lines", this::lines), receive),
                table, status);
        refresh();
    }

    public Node node() {
        return root;
    }

    private void refresh() {
        Ui.run(status, "Loading receipts...", () -> service.receipts(search.getText(), null), list -> {
            table.getItems().setAll(list);
            status.setText(list.size() + " receipt(s).");
        });
    }

    private void lines() {
        GoodsReceipt receipt = table.getSelectionModel().getSelectedItem();
        if (receipt == null) {
            Ui.info("Select a receipt first.");
            return;
        }
        Ui.run(status, "Loading lines...", () -> service.receiptLines(receipt.id()), lines -> Ui.showTable(
                "Receipt " + receipt.receiptNumber(), receipt.orderNumber() + " · " + receipt.supplierName() + " · "
                        + Ui.dateTime(receipt.receivedAt()), lines,
                List.of(Ui.col("SKU", DocumentLine::sku), Ui.col("Product", DocumentLine::productName),
                        Ui.col("Quantity", l -> String.valueOf(l.quantity())), Ui.col("Unit cost", l -> Ui.cost(l.unitAmount())))));
    }

    private void receive() {
        Ui.run(status, "Loading receivable orders...", () -> Stream.concat(
                service.orders("", PurchaseOrderStatus.APPROVED).stream(),
                service.orders("", PurchaseOrderStatus.PARTIALLY_RECEIVED).stream()).toList(), orders -> {
            if (orders.isEmpty()) {
                Ui.info("No approved or partially received orders are waiting for delivery.");
                return;
            }
            Ui.choose("Receive goods", "Choose the order being delivered", orders,
                    o -> o.orderNumber() + " — " + o.supplierName() + " — " + o.receivedUnits() + "/"
                            + o.orderedUnits() + " received").ifPresent(order -> Ui.run(status, "Loading order lines...", () -> service.lines(order.id()),
                    lines -> PurchasingDialogs.receive(order, lines).ifPresent(form -> Ui.run(status, "Recording receipt...",
                            () -> service.receive(order.id(), form.lines(), form.notes()), id -> {
                                status.setText("Receipt " + id.number() + " recorded; stock updated.");
                                refresh();
                            }))));
        });
    }
}
