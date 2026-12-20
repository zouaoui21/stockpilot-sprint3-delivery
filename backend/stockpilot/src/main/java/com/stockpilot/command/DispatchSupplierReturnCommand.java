package com.stockpilot.command;

import com.stockpilot.inventory.StockKey;
import com.stockpilot.inventory.StockReference;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.SupplierReturn;
import com.stockpilot.model.SupplierReturnStatus;
import com.stockpilot.repository.OperationsRepository;
import com.stockpilot.repository.OperationsRepository.ReturnStockLine;
import com.stockpilot.service.BusinessRuleException;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.InventoryService.StockLocks;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Confirms that goods left for the supplier: only now does stock decrease (SUPPLIER_RETURN movements). */
public class DispatchSupplierReturnCommand implements BusinessCommand<String> {
    private final long returnId;
    private final OperationsRepository operations;
    private final InventoryService inventory;

    public DispatchSupplierReturnCommand(long returnId, OperationsRepository operations, InventoryService inventory) {
        this.returnId = returnId;
        this.operations = operations;
        this.inventory = inventory;
    }

    @Override
    public String permission() {
        return "SUPPLIER_RETURN_MANAGE";
    }

    @Override
    public String description() {
        return "Dispatch supplier return " + returnId;
    }

    @Override
    public String execute(Connection c, AuthenticatedUser user) throws SQLException {
        SupplierReturnStatus status = operations.lockSupplierReturn(c, returnId)
                .orElseThrow(() -> new BusinessRuleException("The supplier return no longer exists."));
        if (status != SupplierReturnStatus.PENDING) {
            throw new BusinessRuleException("Only pending supplier returns can be dispatched. This return is "
                    + status.toString().toLowerCase() + ".");
        }
        SupplierReturn supplierReturn = operations.supplierReturn(c, returnId).orElseThrow();
        long warehouseId = supplierReturn.warehouseId();
        List<ReturnStockLine> lines = operations.supplierReturnStockLines(c, returnId);
        StockLocks locks = inventory.lock(c, lines.stream().map(l -> new StockKey(l.productId(), warehouseId)).toList());
        StockReference reference = new StockReference("SUPPLIER_RETURN", returnId, supplierReturn.returnNumber());
        for (ReturnStockLine line : lines) {
            inventory.issue(c, user, locks, new StockKey(line.productId(), warehouseId), line.quantity(),
                    MovementType.SUPPLIER_RETURN, reference, supplierReturn.reason());
        }
        operations.setSupplierReturnStatus(c, returnId, SupplierReturnStatus.DISPATCHED, user.id());
        return supplierReturn.returnNumber();
    }
}
