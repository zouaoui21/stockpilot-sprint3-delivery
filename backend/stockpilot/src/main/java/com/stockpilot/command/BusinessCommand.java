package com.stockpilot.command;

import com.stockpilot.model.AuthenticatedUser;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Command pattern: one requested business operation with everything it needs to run.
 * The {@link CommandExecutor} checks {@link #permission()}, opens the transaction and runs it, so every
 * stock-changing operation is executed, authorized and (from Sprint 3) logged the same way.
 */
public interface BusinessCommand<T> {
    /** Permission code the signed-in user must hold. */
    String permission();

    /** Short human-readable description, e.g. for the activity log. */
    String description();

    T execute(Connection connection, AuthenticatedUser user) throws SQLException;
}
