package com.stockpilot.service;

import com.stockpilot.command.CommandExecutor;
import com.stockpilot.command.FinalizeStocktakeCommand;
import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.Stocktake;
import com.stockpilot.model.StocktakeLine;
import com.stockpilot.model.StocktakeStatus;
import com.stockpilot.repository.DocumentId;
import com.stockpilot.repository.LookupRepository;
import com.stockpilot.repository.LookupRepository.Entity;
import com.stockpilot.repository.OperationsRepository;
import com.stockpilot.security.SessionContext;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Periodic stocktakes: start (snapshot), enter counts, finalize with adjustments, or cancel. */
public class StocktakeService extends ServiceSupport {
    static final int MAX_COUNT = 10_000_000;

    private final OperationsRepository repository;
    private final LookupRepository lookups;
    private final InventoryService inventory;
    private final CommandExecutor executor;

    public StocktakeService(OperationsRepository repository, LookupRepository lookups, InventoryService inventory,
                            CommandExecutor executor, ConnectionProvider connections, TransactionManager transactions,
                            SessionContext session) {
        super(connections, transactions, session);
        this.repository = repository;
        this.lookups = lookups;
        this.inventory = inventory;
        this.executor = executor;
    }

    public List<Stocktake> stocktakes(String search) {
        authorize("STOCKTAKE_VIEW");
        return read(c -> repository.stocktakes(c, search));
    }

    public List<StocktakeLine> lines(long stocktakeId) {
        authorize("STOCKTAKE_VIEW");
        return read(c -> repository.stocktakeLines(c, stocktakeId));
    }

    public DocumentId start(Long warehouseId, String notes) {
        AuthenticatedUser user = authorize("STOCKTAKE_CREATE");
        if (warehouseId == null) {
            throw new BusinessRuleException("Choose the warehouse to count.");
        }
        String cleanNotes = Text.optional(notes, "Notes", 255);
        return write(c -> {
            Optional<Boolean> active = lookups.isActive(c, Entity.WAREHOUSE, warehouseId);
            if (active.isEmpty() || !active.get()) {
                throw new BusinessRuleException("Stocktakes can only be started in an active warehouse.");
            }
            repository.lockWarehouse(c, warehouseId);
            if (repository.hasOpenStocktake(c, warehouseId)) {
                throw new BusinessRuleException("A stocktake is already in progress for this warehouse. "
                        + "Finalize or cancel it first.");
            }
            DocumentId stocktake = repository.insertStocktake(c, warehouseId, cleanNotes, user.id());
            if (repository.snapshotLines(c, stocktake.id(), warehouseId) == 0) {
                throw new BusinessRuleException("There are no active products to count.");
            }
            return stocktake;
        });
    }

    public void saveCounts(long stocktakeId, List<StocktakeCount> counts) {
        authorize("STOCKTAKE_CREATE");
        for (StocktakeCount count : counts) {
            Integer value = count.countedQuantity();
            if (value != null && (value < 0 || value > MAX_COUNT)) {
                throw new BusinessRuleException("Counted quantities must be between 0 and " + MAX_COUNT + ".");
            }
        }
        write(c -> {
            requireInProgress(c, stocktakeId);
            for (StocktakeCount count : counts) {
                repository.updateCount(c, stocktakeId, count.lineId(), count.countedQuantity());
            }
            return null;
        });
    }

    public FinalizeStocktakeCommand.Result finalizeStocktake(long stocktakeId) {
        authorize("STOCK_ADJUST");
        return executor.execute(new FinalizeStocktakeCommand(stocktakeId, repository, inventory));
    }

    public void cancel(long stocktakeId) {
        AuthenticatedUser user = authorize("STOCKTAKE_CREATE");
        write(c -> {
            requireInProgress(c, stocktakeId);
            repository.setStocktakeStatus(c, stocktakeId, StocktakeStatus.CANCELLED, user.id());
            return null;
        });
    }

    private void requireInProgress(Connection c, long stocktakeId) throws SQLException {
        StocktakeStatus status = repository.lockStocktake(c, stocktakeId)
                .orElseThrow(() -> new BusinessRuleException("The stocktake no longer exists."));
        if (status != StocktakeStatus.IN_PROGRESS) {
            throw new BusinessRuleException("This stocktake is " + status.toString().toLowerCase()
                    + " and can no longer be changed.");
        }
    }
}
