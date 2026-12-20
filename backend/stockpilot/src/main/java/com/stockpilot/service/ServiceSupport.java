package com.stockpilot.service;

import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.security.PermissionService;
import com.stockpilot.security.SessionContext;

import java.sql.Connection;
import java.sql.SQLException;

/** Common plumbing for Sprint 2 services: permission checks, reads, transactions and SQL error translation. */
public abstract class ServiceSupport {
    protected final ConnectionProvider connections;
    protected final TransactionManager transactions;
    protected final SessionContext session;
    private final PermissionService permissions = new PermissionService();

    protected ServiceSupport(ConnectionProvider connections, TransactionManager transactions, SessionContext session) {
        this.connections = connections;
        this.transactions = transactions;
        this.session = session;
    }

    @FunctionalInterface
    protected interface SqlWork<T> {
        T apply(Connection connection) throws SQLException;
    }

    protected AuthenticatedUser authorize(String permissionCode) {
        AuthenticatedUser user = session.currentUser().orElse(null);
        permissions.requirePermission(user, permissionCode);
        return user;
    }

    protected AuthenticatedUser signedInUser() {
        return session.currentUser().orElseThrow(
                () -> new com.stockpilot.security.AccessDeniedException("Sign in to continue."));
    }

    protected <T> T read(SqlWork<T> work) {
        try (Connection connection = connections.getConnection()) {
            return work.apply(connection);
        } catch (SQLException exception) {
            throw translate(exception, "The database could not load the requested data. Check the connection and try again.");
        }
    }

    protected <T> T write(SqlWork<T> work) {
        try {
            return transactions.execute(work::apply);
        } catch (SQLException exception) {
            throw translate(exception, "The database could not save the operation. Nothing was changed.");
        }
    }

    /** Turns low-level SQL failures into messages a user can act on. */
    public static RuntimeException translate(SQLException exception, String fallbackMessage) {
        String state = exception.getSQLState();
        int code = exception.getErrorCode();
        if (code == 1213 || code == 1205 || "40001".equals(state)) {
            return new BusinessRuleException("Another user is changing the same records right now. "
                    + "Nothing was saved; please try again.", exception);
        }
        if (code == 1062) {
            return new BusinessRuleException("A record with the same reference already exists.", exception);
        }
        if (code == 3819 || code == 4025 || "23000".equals(state)) {
            return new BusinessRuleException("The operation conflicts with existing data or a business constraint. "
                    + "Nothing was saved.", exception);
        }
        return new DatabaseAccessException(fallbackMessage, exception);
    }
}
