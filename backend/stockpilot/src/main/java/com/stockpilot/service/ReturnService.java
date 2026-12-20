package com.stockpilot.service;

import com.stockpilot.command.CommandExecutor;
import com.stockpilot.command.CustomerReturnCommand;
import com.stockpilot.command.DispatchSupplierReturnCommand;
import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.CustomerReturn;
import com.stockpilot.model.DocumentLine;
import com.stockpilot.model.PurchaseOrder;
import com.stockpilot.model.PurchaseOrderLine;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.model.SupplierReturn;
import com.stockpilot.model.SupplierReturnStatus;
import com.stockpilot.purchasing.state.PurchaseOrderState;
import com.stockpilot.purchasing.state.PurchaseOrderStates;
import com.stockpilot.repository.DocumentId;
import com.stockpilot.repository.OperationsRepository;
import com.stockpilot.repository.PurchasingRepository;
import com.stockpilot.repository.SalesRepository;
import com.stockpilot.security.SessionContext;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Customer returns (linked to a sale) and supplier returns (linked to a received order). */
public class ReturnService extends ServiceSupport {
    private final OperationsRepository operations;
    private final SalesRepository sales;
    private final PurchasingRepository purchasing;
    private final InventoryService inventory;
    private final CommandExecutor executor;

    public ReturnService(OperationsRepository operations, SalesRepository sales, PurchasingRepository purchasing,
                         InventoryService inventory, CommandExecutor executor, ConnectionProvider connections,
                         TransactionManager transactions, SessionContext session) {
        super(connections, transactions, session);
        this.operations = operations;
        this.sales = sales;
        this.purchasing = purchasing;
        this.inventory = inventory;
        this.executor = executor;
    }

    // -------------------------------------------------------- customer returns

    public List<CustomerReturn> customerReturns(String search) {
        authorize("RETURN_VIEW");
        return read(c -> operations.customerReturns(c, search));
    }

    public List<DocumentLine> customerReturnLines(long returnId) {
        authorize("RETURN_VIEW");
        return read(c -> operations.customerReturnLines(c, returnId));
    }

    public DocumentId createCustomerReturn(CustomerReturnInput input) {
        authorize("CUSTOMER_RETURN_CREATE");
        String reason = Text.required(input.reason(), "Return reason", 255);
        return executor.execute(new CustomerReturnCommand(
                new CustomerReturnInput(input.saleId(), reason, input.lines()), sales, operations, inventory));
    }

    // -------------------------------------------------------- supplier returns

    public List<SupplierReturn> supplierReturns(String search) {
        authorize("RETURN_VIEW");
        return read(c -> operations.supplierReturns(c, search));
    }

    public List<DocumentLine> supplierReturnLines(long returnId) {
        authorize("RETURN_VIEW");
        return read(c -> operations.supplierReturnLines(c, returnId));
    }

    /** Orders that have received goods and can therefore be returned to their supplier. */
    public List<PurchaseOrder> returnableOrders(String search) {
        authorize("SUPPLIER_RETURN_MANAGE");
        return read(c -> Stream.concat(
                        purchasing.orders(c, search, PurchaseOrderStatus.PARTIALLY_RECEIVED).stream(),
                        purchasing.orders(c, search, PurchaseOrderStatus.RECEIVED).stream())
                .sorted((a, b) -> Long.compare(b.id(), a.id())).toList());
    }

    /** Creates a pending return. Stock does not change until the return is dispatched. */
    public DocumentId createSupplierReturn(SupplierReturnInput input) {
        AuthenticatedUser user = authorize("SUPPLIER_RETURN_MANAGE");
        String reason = Text.required(input.reason(), "Return reason", 255);
        List<SupplierReturnLineInput> lines = input.lines().stream().filter(l -> l.quantity() != 0).toList();
        if (lines.isEmpty()) {
            throw new BusinessRuleException("Enter a quantity to return for at least one line.");
        }
        return write(c -> {
            PurchaseOrderStatus status = purchasing.lockOrder(c, input.orderId())
                    .orElseThrow(() -> new BusinessRuleException("The purchase order no longer exists."));
            PurchaseOrderState state = PurchaseOrderStates.of(status);
            if (!state.canReturnToSupplier()) {
                throw new BusinessRuleException("Goods can only be returned from orders that were received. "
                        + "This order is " + status.label().toLowerCase() + ".");
            }
            PurchaseOrder order = purchasing.order(c, input.orderId()).orElseThrow();
            Map<Long, PurchaseOrderLine> orderLines = purchasing.lines(c, input.orderId()).stream()
                    .collect(Collectors.toMap(PurchaseOrderLine::id, Function.identity()));
            Set<Long> seen = new HashSet<>();
            for (SupplierReturnLineInput line : lines) {
                PurchaseOrderLine orderLine = orderLines.get(line.orderLineId());
                if (orderLine == null) {
                    throw new BusinessRuleException("A returned line does not belong to order " + order.orderNumber() + ".");
                }
                if (!seen.add(line.orderLineId())) {
                    throw new BusinessRuleException("Each order line can appear only once per return.");
                }
                if (line.quantity() < 0 || line.quantity() > orderLine.returnableQuantity()) {
                    throw new BusinessRuleException("Cannot return " + line.quantity() + " × " + orderLine.sku() + ": "
                            + orderLine.returnableQuantity() + " received unit(s) are not yet returned.");
                }
            }
            DocumentId supplierReturn = operations.insertSupplierReturn(c, order.id(), order.supplierId(),
                    order.warehouseId(), reason, user.id());
            for (SupplierReturnLineInput line : lines) {
                PurchaseOrderLine orderLine = orderLines.get(line.orderLineId());
                operations.insertSupplierReturnLine(c, supplierReturn.id(), orderLine.id(), orderLine.productId(),
                        line.quantity(), orderLine.unitCost());
            }
            return supplierReturn;
        });
    }

    public String dispatchSupplierReturn(long returnId) {
        authorize("SUPPLIER_RETURN_MANAGE");
        return executor.execute(new DispatchSupplierReturnCommand(returnId, operations, inventory));
    }

    public void cancelSupplierReturn(long returnId) {
        AuthenticatedUser user = authorize("SUPPLIER_RETURN_MANAGE");
        write(c -> {
            SupplierReturnStatus status = operations.lockSupplierReturn(c, returnId)
                    .orElseThrow(() -> new BusinessRuleException("The supplier return no longer exists."));
            if (status != SupplierReturnStatus.PENDING) {
                throw new BusinessRuleException("Only pending supplier returns can be cancelled.");
            }
            operations.setSupplierReturnStatus(c, returnId, SupplierReturnStatus.CANCELLED, user.id());
            return null;
        });
    }
}
