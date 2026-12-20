package com.stockpilot.command;

import com.stockpilot.inventory.StockKey;
import com.stockpilot.inventory.StockReference;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.MovementType;
import com.stockpilot.repository.DocumentId;
import com.stockpilot.repository.OperationsRepository;
import com.stockpilot.service.BusinessRuleException;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.InventoryService.StockLocks;
import com.stockpilot.service.ProductQuantity;
import com.stockpilot.service.TransferInput;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Moves stock between two warehouses in one transaction: the source issue (TRANSFER_OUT) and the destination
 * receipt (TRANSFER_IN) are recorded together, and the goods keep their cost when they arrive.
 */
public class TransferStockCommand implements BusinessCommand<DocumentId> {
    private final TransferInput input;
    private final OperationsRepository operations;
    private final InventoryService inventory;

    /** @param input already checked for shape by the service */
    public TransferStockCommand(TransferInput input, OperationsRepository operations, InventoryService inventory) {
        this.input = input;
        this.operations = operations;
        this.inventory = inventory;
    }

    @Override
    public String permission() {
        return "TRANSFER_CREATE";
    }

    @Override
    public String description() {
        return "Transfer stock between warehouses";
    }

    @Override
    public DocumentId execute(Connection c, AuthenticatedUser user) throws SQLException {
        long source = input.sourceWarehouseId();
        long destination = input.destinationWarehouseId();
        List<StockKey> keys = new ArrayList<>();
        for (ProductQuantity line : input.lines()) {
            keys.add(new StockKey(line.productId(), source));
            keys.add(new StockKey(line.productId(), destination));
        }
        StockLocks locks = inventory.lock(c, keys);
        for (ProductQuantity line : input.lines()) {
            StockKey from = new StockKey(line.productId(), source);
            if (locks.quantity(from) < line.quantity()) {
                throw new BusinessRuleException("Not enough stock to transfer " + locks.label(from) + ": "
                        + locks.quantity(from) + " available, " + line.quantity() + " requested.");
            }
        }
        DocumentId transfer = operations.insertTransfer(c, source, destination, input.notes(), user.id());
        StockReference reference = new StockReference("TRANSFER", transfer.id(), transfer.number());
        for (ProductQuantity line : input.lines()) {
            BigDecimal cost = inventory.issue(c, user, locks, new StockKey(line.productId(), source), line.quantity(),
                    MovementType.TRANSFER_OUT, reference, input.notes());
            inventory.receive(c, user, locks, new StockKey(line.productId(), destination), line.quantity(), cost,
                    MovementType.TRANSFER_IN, reference, input.notes());
            operations.insertTransferLine(c, transfer.id(), line.productId(), line.quantity(), cost);
        }
        return transfer;
    }
}
