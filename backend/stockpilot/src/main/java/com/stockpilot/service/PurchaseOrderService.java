package com.stockpilot.service;

import com.stockpilot.activity.ActivityRecorder;
import com.stockpilot.command.CommandExecutor;
import com.stockpilot.command.ReceiveGoodsCommand;
import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.DocumentLine;
import com.stockpilot.model.GoodsReceipt;
import com.stockpilot.model.PurchaseOrder;
import com.stockpilot.model.PurchaseOrderLine;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.model.SupplierInvoice;
import com.stockpilot.notification.NotificationFactory;
import com.stockpilot.notification.NotificationWriter;
import com.stockpilot.purchasing.state.PurchaseOrderState;
import com.stockpilot.purchasing.state.PurchaseOrderStates;
import com.stockpilot.purchasing.validation.OrderValidationContext;
import com.stockpilot.purchasing.validation.OrderValidationHandler;
import com.stockpilot.repository.DocumentId;
import com.stockpilot.repository.LookupRepository;
import com.stockpilot.repository.LookupRepository.Entity;
import com.stockpilot.repository.PurchasingRepository;
import com.stockpilot.security.SessionContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.function.UnaryOperator;

/** Supplier orders: drafting, lifecycle (State), validation (Chain of Responsibility), receipts and invoices. */
public class PurchaseOrderService extends ServiceSupport {
    private final PurchasingRepository repository;
    private final LookupRepository lookups;
    private final InventoryService inventory;
    private final CommandExecutor executor;
    private final NotificationFactory notifications;
    private final NotificationWriter notificationWriter;
    private final OrderValidationHandler validation = OrderValidationHandler.defaultChain();
    private final Clock clock;
    private ActivityRecorder activity = ActivityRecorder.NONE;

    public PurchaseOrderService(PurchasingRepository repository, LookupRepository lookups, InventoryService inventory,
                                CommandExecutor executor, NotificationFactory notifications,
                                NotificationWriter notificationWriter, ConnectionProvider connections,
                                TransactionManager transactions, SessionContext session, Clock clock) {
        super(connections, transactions, session);
        this.repository = repository;
        this.lookups = lookups;
        this.inventory = inventory;
        this.executor = executor;
        this.notifications = notifications;
        this.notificationWriter = notificationWriter;
        this.clock = clock;
    }

    /**
     * Sprint 3: lets the activity log record order approvals, cancellations and supplier invoices, which do not
     * go through the command executor. Optional, so existing callers and tests are unaffected.
     */
    public void setActivityRecorder(ActivityRecorder recorder) {
        this.activity = recorder == null ? ActivityRecorder.NONE : recorder;
    }

    // ---------------------------------------------------------------- queries

    public List<PurchaseOrder> orders(String search, PurchaseOrderStatus status) {
        authorize("PURCHASE_ORDER_VIEW");
        return read(c -> repository.orders(c, search, status));
    }

    public List<PurchaseOrderLine> lines(long orderId) {
        authorize("PURCHASE_ORDER_VIEW");
        return read(c -> repository.lines(c, orderId));
    }

    public List<GoodsReceipt> receipts(String search, Long orderId) {
        authorize("GOODS_RECEIPT_VIEW");
        return read(c -> repository.receipts(c, search, orderId));
    }

    public List<DocumentLine> receiptLines(long receiptId) {
        authorize("GOODS_RECEIPT_VIEW");
        return read(c -> repository.receiptLines(c, receiptId));
    }

    public List<SupplierInvoice> supplierInvoices(String search, Long orderId) {
        authorize("PURCHASE_ORDER_VIEW");
        return read(c -> repository.supplierInvoices(c, search, orderId));
    }

    // ------------------------------------------------------------- lifecycle

    public DocumentId createDraft(PurchaseOrderInput input) {
        AuthenticatedUser user = authorize("PURCHASE_ORDER_CREATE");
        PurchaseOrderInput clean = clean(input);
        LocalDate today = LocalDate.now(clock);
        return write(c -> {
            validate(c, clean, today);
            DocumentId id = repository.insertOrder(c, clean, today, user.id());
            repository.replaceLines(c, id.id(), clean);
            return id;
        });
    }

    public void updateDraft(long orderId, PurchaseOrderInput input) {
        authorize("PURCHASE_ORDER_CREATE");
        PurchaseOrderInput clean = clean(input);
        write(c -> {
            state(c, orderId).ensureEditable();
            PurchaseOrder order = repository.order(c, orderId).orElseThrow();
            validate(c, clean, order.orderDate());
            repository.updateOrderHeader(c, orderId, clean);
            repository.replaceLines(c, orderId, clean);
            return null;
        });
    }

    /** Submits a draft for approval. The order is validated again because reference data may have changed. */
    public void submit(long orderId) {
        AuthenticatedUser user = authorize("PURCHASE_ORDER_CREATE");
        transition(user, orderId, PurchaseOrderState::submit, null, true);
    }

    public void returnToDraft(long orderId) {
        AuthenticatedUser user = authorize("PURCHASE_ORDER_APPROVE");
        transition(user, orderId, PurchaseOrderState::returnToDraft, null, false);
    }

    public void approve(long orderId) {
        AuthenticatedUser user = authorize("PURCHASE_ORDER_APPROVE");
        transition(user, orderId, PurchaseOrderState::approve, null, true);
    }

    public void cancel(long orderId, String reason) {
        AuthenticatedUser user = authorize("PURCHASE_ORDER_CANCEL");
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.isEmpty()) {
            throw new BusinessRuleException("Enter a reason for cancelling the order.");
        }
        if (cleanReason.length() > 255) {
            throw new BusinessRuleException("The cancellation reason must be no longer than 255 characters.");
        }
        transition(user, orderId, PurchaseOrderState::cancel, cleanReason, false);
    }

    public DocumentId receive(long orderId, List<ReceiptLineInput> lines, String notes) {
        authorize("GOODS_RECEIPT_CREATE");
        return executor.execute(new ReceiveGoodsCommand(orderId, lines, notes, repository, inventory, notifications,
                notificationWriter));
    }

    public long recordSupplierInvoice(SupplierInvoiceInput input) {
        AuthenticatedUser user = authorize("SUPPLIER_INVOICE_CREATE");
        if (input.supplierId() == null) {
            throw new BusinessRuleException("Choose the supplier who issued the invoice.");
        }
        String reference = input.reference() == null ? "" : input.reference().trim();
        if (reference.isEmpty() || reference.length() > 60) {
            throw new BusinessRuleException("Enter the supplier's invoice reference (up to 60 characters).");
        }
        if (input.invoiceDate() == null) {
            throw new BusinessRuleException("Enter the invoice date.");
        }
        if (input.invoiceDate().isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException("The invoice date cannot be in the future.");
        }
        BigDecimal amount = input.amount();
        if (amount == null || amount.signum() < 0 || amount.stripTrailingZeros().scale() > 3
                || amount.compareTo(new BigDecimal("99999999999")) > 0) {
            throw new BusinessRuleException("The invoice amount must be zero or greater with at most 3 decimals.");
        }
        SupplierInvoiceInput clean = new SupplierInvoiceInput(input.supplierId(), input.orderId(), reference,
                input.invoiceDate(), amount);
        long invoiceId = write(c -> {
            if (lookups.isActive(c, Entity.SUPPLIER, clean.supplierId()).isEmpty()) {
                throw new BusinessRuleException("The supplier no longer exists.");
            }
            if (clean.orderId() != null) {
                PurchaseOrder order = repository.order(c, clean.orderId())
                        .orElseThrow(() -> new BusinessRuleException("The linked purchase order no longer exists."));
                if (order.supplierId() != clean.supplierId()) {
                    throw new BusinessRuleException("The linked purchase order belongs to another supplier.");
                }
                if (order.status() == PurchaseOrderStatus.DRAFT || order.status() == PurchaseOrderStatus.CANCELLED) {
                    throw new BusinessRuleException("An invoice cannot be linked to a "
                            + order.status().label().toLowerCase() + " order.");
                }
            }
            return repository.insertSupplierInvoice(c, clean, user.id());
        });
        activity.record(user, "SUPPLIER_INVOICE_CREATE", "Record supplier invoice " + clean.reference());
        return invoiceId;
    }

    // ---------------------------------------------------------------- helpers

    private void transition(AuthenticatedUser user, long orderId, java.util.function.Function<PurchaseOrderState,
            PurchaseOrderStatus> action, String reason, boolean revalidate) {
        Transitioned done = write(c -> {
            PurchaseOrderState state = state(c, orderId);
            PurchaseOrderStatus next = action.apply(state);
            PurchaseOrder order = repository.order(c, orderId).orElseThrow();
            if (revalidate) {
                validate(c, inputOf(order, repository.lines(c, orderId)), order.orderDate());
            }
            repository.updateStatus(c, orderId, next, user.id(), reason);
            notificationWriter.write(c, notifications.orderStatusChanged(order.orderNumber(), order.supplierName(), next));
            return new Transitioned(next, "Order " + order.orderNumber() + " (" + order.supplierName() + ") is now "
                    + next.label().toLowerCase());
        });
        activity.record(user, "PURCHASE_ORDER_" + done.status().name(), done.description());
    }

    /** What a lifecycle transition did, kept for the activity log once the transaction has committed. */
    private record Transitioned(PurchaseOrderStatus status, String description) {
    }

    private PurchaseOrderState state(Connection c, long orderId) throws SQLException {
        return PurchaseOrderStates.of(repository.lockOrder(c, orderId)
                .orElseThrow(() -> new BusinessRuleException("The purchase order no longer exists.")));
    }

    private void validate(Connection c, PurchaseOrderInput input, LocalDate orderDate) throws SQLException {
        OrderValidationContext context = new OrderValidationContext(input, orderDate,
                lookups.isActive(c, Entity.SUPPLIER, input.supplierId()),
                lookups.isActive(c, Entity.WAREHOUSE, input.warehouseId()),
                lookups.productsActive(c, input.lines().stream().map(PurchaseOrderLineInput::productId).toList()));
        validation.validate(context);
    }

    private static PurchaseOrderInput inputOf(PurchaseOrder order, List<PurchaseOrderLine> lines) {
        return new PurchaseOrderInput(order.supplierId(), order.warehouseId(), order.expectedDate(), order.notes(),
                lines.stream().map(l -> new PurchaseOrderLineInput(l.productId(), l.orderedQuantity(), l.unitCost()))
                        .toList());
    }

    private static PurchaseOrderInput clean(PurchaseOrderInput input) {
        if (input == null) {
            throw new BusinessRuleException("The purchase order is empty.");
        }
        UnaryOperator<String> trim = value -> value == null || value.isBlank() ? null : value.trim();
        String notes = trim.apply(input.notes());
        if (notes != null && notes.length() > 5000) {
            throw new BusinessRuleException("Notes must be no longer than 5000 characters.");
        }
        return new PurchaseOrderInput(input.supplierId(), input.warehouseId(), input.expectedDate(), notes,
                input.lines());
    }
}
