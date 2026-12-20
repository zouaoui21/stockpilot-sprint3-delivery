package com.stockpilot.command;

import com.stockpilot.inventory.StockKey;
import com.stockpilot.inventory.StockReference;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.Sale;
import com.stockpilot.model.SaleLine;
import com.stockpilot.repository.DocumentId;
import com.stockpilot.repository.OperationsRepository;
import com.stockpilot.repository.SalesRepository;
import com.stockpilot.service.BusinessRuleException;
import com.stockpilot.service.CustomerReturnInput;
import com.stockpilot.service.CustomerReturnLineInput;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.InventoryService.StockLocks;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Records goods returned by a customer against the original sale. Resellable goods go back into the sale's
 * warehouse at their original cost (CUSTOMER_RETURN movement); damaged goods are recorded without stock change.
 */
public class CustomerReturnCommand implements BusinessCommand<DocumentId> {
    private final CustomerReturnInput input;
    private final SalesRepository sales;
    private final OperationsRepository operations;
    private final InventoryService inventory;

    /** @param input reason already validated by the service */
    public CustomerReturnCommand(CustomerReturnInput input, SalesRepository sales, OperationsRepository operations,
                                 InventoryService inventory) {
        this.input = input;
        this.sales = sales;
        this.operations = operations;
        this.inventory = inventory;
    }

    @Override
    public String permission() {
        return "CUSTOMER_RETURN_CREATE";
    }

    @Override
    public String description() {
        return "Record customer return for sale " + input.saleId();
    }

    @Override
    public DocumentId execute(Connection c, AuthenticatedUser user) throws SQLException {
        List<CustomerReturnLineInput> lines = input.lines().stream().filter(l -> l.quantity() != 0).toList();
        if (lines.isEmpty()) {
            throw new BusinessRuleException("Enter a returned quantity for at least one line.");
        }
        if (!sales.lockSale(c, input.saleId())) {
            throw new BusinessRuleException("The original sale no longer exists.");
        }
        Sale sale = sales.sale(c, input.saleId()).orElseThrow();
        Map<Long, SaleLine> saleLines = sales.saleLines(c, input.saleId()).stream()
                .collect(Collectors.toMap(SaleLine::id, Function.identity()));

        Set<Long> seen = new HashSet<>();
        BigDecimal refund = BigDecimal.ZERO;
        for (CustomerReturnLineInput line : lines) {
            SaleLine saleLine = saleLines.get(line.saleLineId());
            if (saleLine == null) {
                throw new BusinessRuleException("A returned line does not belong to sale " + sale.saleNumber() + ".");
            }
            if (!seen.add(line.saleLineId())) {
                throw new BusinessRuleException("Each sale line can appear only once per return.");
            }
            if (line.quantity() < 0 || line.quantity() > saleLine.returnableQuantity()) {
                throw new BusinessRuleException("Cannot return " + line.quantity() + " × " + saleLine.sku() + ": "
                        + saleLine.returnableQuantity() + " of " + saleLine.quantity() + " can still be returned.");
            }
            refund = refund.add(refundFor(saleLine, line.quantity()));
        }

        List<CustomerReturnLineInput> restocked = lines.stream().filter(CustomerReturnLineInput::restock).toList();
        StockLocks locks = inventory.lock(c, restocked.stream()
                .map(l -> new StockKey(saleLines.get(l.saleLineId()).productId(), sale.warehouseId())).toList());
        DocumentId customerReturn = operations.insertCustomerReturn(c, sale.id(), sale.warehouseId(), input.reason(),
                refund, user.id());
        StockReference reference = new StockReference("CUSTOMER_RETURN", customerReturn.id(), customerReturn.number());
        for (CustomerReturnLineInput line : lines) {
            SaleLine saleLine = saleLines.get(line.saleLineId());
            operations.insertCustomerReturnLine(c, customerReturn.id(), saleLine.id(), saleLine.productId(),
                    line.quantity(), line.restock(), refundFor(saleLine, line.quantity()));
            if (line.restock()) {
                inventory.receive(c, user, locks, new StockKey(saleLine.productId(), sale.warehouseId()),
                        line.quantity(), saleLine.unitCost(), MovementType.CUSTOMER_RETURN, reference, input.reason());
            }
        }
        return customerReturn;
    }

    private static BigDecimal refundFor(SaleLine line, int quantity) {
        return line.unitPrice().multiply(BigDecimal.valueOf(quantity)).setScale(3, RoundingMode.HALF_UP);
    }
}
