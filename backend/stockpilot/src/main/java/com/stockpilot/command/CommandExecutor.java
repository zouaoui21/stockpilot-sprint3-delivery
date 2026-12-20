package com.stockpilot.command;

import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.security.PermissionService;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.ServiceSupport;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Invoker of the Command pattern: authorization + one atomic transaction per command. */
public class CommandExecutor {
    private final TransactionManager transactions;
    private final SessionContext session;
    private final PermissionService permissions = new PermissionService();
    private final List<CommandListener> listeners = new CopyOnWriteArrayList<>();

    public CommandExecutor(TransactionManager transactions, SessionContext session) {
        this.transactions = transactions;
        this.session = session;
    }

    /** Hook for the Sprint 3 activity log: called after a command commits. */
    public void addListener(CommandListener listener) {
        listeners.add(listener);
    }

    public <T> T execute(BusinessCommand<T> command) {
        AuthenticatedUser user = session.currentUser().orElse(null);
        permissions.requirePermission(user, command.permission());
        T result;
        try {
            result = transactions.execute(connection -> command.execute(connection, user));
        } catch (SQLException exception) {
            throw ServiceSupport.translate(exception,
                    "The database could not complete \"" + command.description() + "\". Nothing was changed.");
        }
        for (CommandListener listener : listeners) {
            listener.completed(command, user, result);
        }
        return result;
    }

    @FunctionalInterface
    public interface CommandListener {
        void completed(BusinessCommand<?> command, AuthenticatedUser user, Object result);
    }
}
