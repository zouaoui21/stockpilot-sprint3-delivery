package com.stockpilot.command;

import com.stockpilot.inventory.StockKey;
import com.stockpilot.inventory.StockReference;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.Stocktake;
import com.stockpilot.model.StocktakeLine;
import com.stockpilot.model.StocktakeStatus;
import com.stockpilot.repository.OperationsRepository;
import com.stockpilot.service.BusinessRuleException;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.InventoryService.StockLocks;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * AdjustStock command: finalizes a stocktake. For every counted line the system quantity is compared with the
 * count at this moment and an ADJUSTMENT movement fixes the difference, keeping the user and the stocktake
 * reference. Uncounted lines are left unchanged.
 */
public class FinalizeStocktakeCommand implements BusinessCommand<FinalizeStocktakeCommand.Result> {
    public record Result(String stocktakeNumber, int countedLines, int adjustedLines, int netChange) {
    }

    private final long stocktakeId;
    private final OperationsRepository operations;
    private final InventoryService inventory;

    public FinalizeStocktakeCommand(long stocktakeId, OperationsRepository operations, InventoryService inventory) {
        this.stocktakeId = stocktakeId;
        this.operations = operations;
        this.inventory = inventory;
    }

    @Override
    public String permission() {
        return "STOCK_ADJUST";
    }

    @Override
    public String description() {
        return "Finalize stocktake " + stocktakeId;
    }

    @Override
    public Result execute(Connection c, AuthenticatedUser user) throws SQLException {
        StocktakeStatus status = operations.lockStocktake(c, stocktakeId)
                .orElseThrow(() -> new BusinessRuleException("The stocktake no longer exists."));
        if (status != StocktakeStatus.IN_PROGRESS) {
            throw new BusinessRuleException("This stocktake is already " + status.toString().toLowerCase() + ".");
        }
        Stocktake stocktake = operations.stocktake(c, stocktakeId).orElseThrow();
        List<StocktakeLine> counted = operations.stocktakeLines(c, stocktakeId).stream()
                .filter(line -> line.countedQuantity() != null).toList();
        if (counted.isEmpty()) {
            throw new BusinessRuleException("Enter at least one counted quantity before finalizing.");
        }
        StockLocks locks = inventory.lock(c, counted.stream()
                .map(line -> new StockKey(line.productId(), stocktake.warehouseId())).toList());
        StockReference reference = new StockReference("STOCKTAKE", stocktakeId, stocktake.stocktakeNumber());
        String reason = "Stocktake " + stocktake.stocktakeNumber() + " count difference";
        int adjusted = 0;
        int net = 0;
        for (StocktakeLine line : counted) {
            StockKey key = new StockKey(line.productId(), stocktake.warehouseId());
            int systemQuantity = locks.quantity(key);
            int difference = inventory.adjustTo(c, user, locks, key, line.countedQuantity(), reference, reason);
            operations.recordAdjustment(c, line.id(), systemQuantity, difference);
            if (difference != 0) {
                adjusted++;
                net += difference;
            }
        }
        operations.setStocktakeStatus(c, stocktakeId, StocktakeStatus.FINALIZED, user.id());
        return new Result(stocktake.stocktakeNumber(), counted.size(), adjusted, net);
    }
}
