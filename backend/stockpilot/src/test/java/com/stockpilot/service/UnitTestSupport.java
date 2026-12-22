package com.stockpilot.service;

import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.security.SessionContext;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.Set;

/** Helpers for unit tests that must run without a database: a session with chosen permissions and a fake connection. */
public final class UnitTestSupport {
    private UnitTestSupport() {
    }

    public static SessionContext sessionWith(String... permissions) {
        SessionContext session = new SessionContext();
        session.signIn(user(permissions));
        return session;
    }

    public static AuthenticatedUser user(String... permissions) {
        return new AuthenticatedUser(7, "tester", "Test", "User", Set.of("TEST"), Set.of(permissions));
    }

    /** A connection whose every method does nothing and returns a default value, so no database is needed. */
    public static ConnectionProvider connections() {
        return () -> (Connection) Proxy.newProxyInstance(UnitTestSupport.class.getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    Class<?> type = method.getReturnType();
                    if (type == boolean.class) {
                        return false;
                    }
                    if (type == int.class) {
                        return 0;
                    }
                    if (type == long.class) {
                        return 0L;
                    }
                    return null;
                });
    }

    public static TransactionManager transactions() {
        return new TransactionManager(connections());
    }
}
