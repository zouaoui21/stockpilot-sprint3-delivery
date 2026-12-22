package com.stockpilot.activity;

import com.stockpilot.command.BusinessCommand;
import com.stockpilot.command.CommandExecutor;
import com.stockpilot.command.CompleteSaleCommand;
import com.stockpilot.command.FinalizeStocktakeCommand;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.repository.DocumentId;

/**
 * Observer of the Command pattern: {@link CommandExecutor} notifies every registered listener after a command has
 * committed. This listener turns each completed command into an activity-log line, so stock-changing operations
 * are logged without any of the commands or services knowing that a log exists.
 */
public class ActivityLogListener implements CommandExecutor.CommandListener {
    private final ActivityRecorder recorder;

    public ActivityLogListener(ActivityRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public void completed(BusinessCommand<?> command, AuthenticatedUser user, Object result) {
        try {
            String reference = reference(result);
            String description = reference == null ? command.description() : command.description() + " (" + reference + ")";
            recorder.record(user, command.permission(), description);
        } catch (RuntimeException exception) {
            // The command has already committed: never let logging break it.
        }
    }

    /** The business document number a command produced, when it produced one. */
    static String reference(Object result) {
        return switch (result) {
            case DocumentId id -> id.number();
            case CompleteSaleCommand.Result sale -> sale.invoice() != null ? sale.invoice().number()
                    : sale.sale() == null ? null : sale.sale().number();
            case FinalizeStocktakeCommand.Result stocktake -> stocktake.stocktakeNumber();
            case null, default -> null;
        };
    }
}
