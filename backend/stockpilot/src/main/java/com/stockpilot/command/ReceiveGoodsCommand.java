package com.stockpilot.command;

import com.stockpilot.inventory.StockKey;
import com.stockpilot.inventory.StockReference;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.PurchaseOrder;
import com.stockpilot.model.PurchaseOrderLine;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.notification.NotificationFactory;
import com.stockpilot.notification.NotificationWriter;
import com.stockpilot.purchasing.state.PurchaseOrderState;
import com.stockpilot.purchasing.state.PurchaseOrderStates;
import com.stockpilot.repository.DocumentId;
import com.stockpilot.repository.PurchasingRepository;
import com.stockpilot.service.BusinessRuleException;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.InventoryService.StockLocks;
import com.stockpilot.service.ReceiptLineInput;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Records a full or partial delivery: goods receipt + lines, received quantities on the order, stock increase
 * with weighted-average cost, movements, order status and notifications — all in one transaction.
 */
public class ReceiveGoodsCommand implements BusinessCommand<DocumentId> {
    private final long orderId;
    private final List<ReceiptLineInput> lines;
    private final String notes;
    private final PurchasingRepository purchasing;
    private final InventoryService inventory;
    private final NotificationFactory notifications;
    private final NotificationWriter notificationWriter;

    public ReceiveGoodsCommand(long orderId, List<ReceiptLineInput> lines, String notes, PurchasingRepository purchasing,
                               InventoryService inventory, NotificationFactory notifications,
                               NotificationWriter notificationWriter) {
        this.orderId = orderId;
        this.lines = lines == null ? List.of() : lines.stream().filter(line -> line.quantity() != 0).toList();
        this.notes = notes;
        this.purchasing = purchasing;
        this.inventory = inventory;
        this.notifications = notifications;
        this.notificationWriter = notificationWriter;
    }

    @Override
    public String permission() {
        return "GOODS_RECEIPT_CREATE";
    }

    @Override
    public String description() {
        return "Receive goods for purchase order " + orderId;
    }

    @Override
    public DocumentId execute(Connection c, AuthenticatedUser user) throws SQLException {
        if (lines.isEmpty()) {
            throw new BusinessRuleException("Enter a received quantity for at least one line.");
        }
        PurchaseOrderStatus status = purchasing.lockOrder(c, orderId)
                .orElseThrow(() -> new BusinessRuleException("The purchase order no longer exists."));
        PurchaseOrderState state = PurchaseOrderStates.of(status);
        if (!state.canReceive()) {
            state.receive(false); // throws the state's explanation
        }
        PurchaseOrder order = purchasing.order(c, orderId).orElseThrow();
        Map<Long, PurchaseOrderLine> orderLines = purchasing.lines(c, orderId).stream()
                .collect(Collectors.toMap(PurchaseOrderLine::id, Function.identity()));

        Set<Long> seen = new HashSet<>();
        for (ReceiptLineInput line : lines) {
            PurchaseOrderLine orderLine = orderLines.get(line.orderLineId());
            if (orderLine == null) {
                throw new BusinessRuleException("A receipt line does not belong to this purchase order.");
            }
            if (!seen.add(line.orderLineId())) {
                throw new BusinessRuleException("Each order line can appear only once per receipt.");
            }
            if (line.quantity() < 0) {
                throw new BusinessRuleException("Received quantities cannot be negative.");
            }
            if (line.quantity() > orderLine.remainingQuantity()) {
                throw new BusinessRuleException("Cannot receive " + line.quantity() + " × " + orderLine.sku()
                        + ": only " + orderLine.remainingQuantity() + " remain on the order.");
            }
            if (line.unitCost() != null && (line.unitCost().signum() < 0 || line.unitCost().stripTrailingZeros().scale() > 4)) {
                throw new BusinessRuleException("The actual unit cost for " + orderLine.sku()
                        + " must be zero or greater with at most 4 decimals.");
            }
        }

        StockLocks locks = inventory.lock(c, lines.stream()
                .map(line -> new StockKey(orderLines.get(line.orderLineId()).productId(), order.warehouseId()))
                .toList());
        DocumentId receipt = purchasing.insertReceipt(c, orderId, order.warehouseId(), blankToNull(notes), user.id());
        StockReference reference = new StockReference("GOODS_RECEIPT", receipt.id(), receipt.number());
        for (ReceiptLineInput line : lines) {
            PurchaseOrderLine orderLine = orderLines.get(line.orderLineId());
            BigDecimal cost = line.unitCost() == null ? orderLine.unitCost() : line.unitCost();
            purchasing.insertReceiptLine(c, receipt.id(), orderLine.id(), orderLine.productId(), line.quantity(), cost);
            purchasing.addReceivedQuantity(c, orderLine.id(), line.quantity());
            inventory.receive(c, user, locks, new StockKey(orderLine.productId(), order.warehouseId()), line.quantity(),
                    cost, MovementType.PURCHASE_RECEIPT, reference, "Receipt for " + order.orderNumber());
        }

        boolean fullyReceived = purchasing.lines(c, orderId).stream().allMatch(l -> l.remainingQuantity() == 0);
        PurchaseOrderStatus next = state.receive(fullyReceived);
        purchasing.updateStatus(c, orderId, next, user.id(), null);
        if (next != status) {
            notificationWriter.write(c, notifications.orderStatusChanged(order.orderNumber(), order.supplierName(), next));
        }
        return receipt;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > 255) {
            throw new BusinessRuleException("Receipt notes must be no longer than 255 characters.");
        }
        return trimmed;
    }
}
