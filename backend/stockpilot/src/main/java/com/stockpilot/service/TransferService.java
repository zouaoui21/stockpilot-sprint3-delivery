package com.stockpilot.service;

import com.stockpilot.command.CommandExecutor;
import com.stockpilot.command.TransferStockCommand;
import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.DocumentLine;
import com.stockpilot.model.StockTransfer;
import com.stockpilot.repository.DocumentId;
import com.stockpilot.repository.OperationsRepository;
import com.stockpilot.security.SessionContext;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class TransferService extends ServiceSupport {
    private final OperationsRepository repository;
    private final InventoryService inventory;
    private final CommandExecutor executor;

    public TransferService(OperationsRepository repository, InventoryService inventory, CommandExecutor executor,
                           ConnectionProvider connections, TransactionManager transactions, SessionContext session) {
        super(connections, transactions, session);
        this.repository = repository;
        this.inventory = inventory;
        this.executor = executor;
    }

    public List<StockTransfer> transfers(String search) {
        authorize("TRANSFER_VIEW");
        return read(c -> repository.transfers(c, search));
    }

    public List<DocumentLine> transferLines(long transferId) {
        authorize("TRANSFER_VIEW");
        return read(c -> repository.transferLines(c, transferId));
    }

    public DocumentId transfer(TransferInput input) {
        authorize("TRANSFER_CREATE");
        if (input == null || input.sourceWarehouseId() == null || input.destinationWarehouseId() == null) {
            throw new BusinessRuleException("Choose both the source and the destination warehouse.");
        }
        if (input.sourceWarehouseId().equals(input.destinationWarehouseId())) {
            throw new BusinessRuleException("The source and destination warehouses must be different.");
        }
        if (input.lines().isEmpty()) {
            throw new BusinessRuleException("Add at least one product to transfer.");
        }
        Set<Long> products = new HashSet<>();
        for (ProductQuantity line : input.lines()) {
            if (!products.add(line.productId())) {
                throw new BusinessRuleException("Each product can appear only once per transfer.");
            }
            if (line.quantity() <= 0 || line.quantity() > SalesService.MAX_LINE_QUANTITY) {
                throw new BusinessRuleException("Transfer quantities must be between 1 and "
                        + SalesService.MAX_LINE_QUANTITY + ".");
            }
        }
        TransferInput clean = new TransferInput(input.sourceWarehouseId(), input.destinationWarehouseId(),
                Text.optional(input.notes(), "Notes", 255), input.lines());
        return executor.execute(new TransferStockCommand(clean, repository, inventory));
    }
}
