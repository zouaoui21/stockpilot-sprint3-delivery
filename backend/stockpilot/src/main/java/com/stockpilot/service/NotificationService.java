package com.stockpilot.service;

import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.Notification;
import com.stockpilot.repository.NotificationRepository;
import com.stockpilot.security.SessionContext;

import java.util.List;

/** Notifications visible to the signed-in user, based on the permissions each notification requires. */
public class NotificationService extends ServiceSupport {
    private static final int LIMIT = 100;
    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository, ConnectionProvider connections,
                               TransactionManager transactions, SessionContext session) {
        super(connections, transactions, session);
        this.repository = repository;
    }

    public List<Notification> notifications() {
        AuthenticatedUser user = signedInUser();
        return read(c -> repository.visibleTo(c, user.id(), user.permissionCodes(), LIMIT));
    }

    public long unreadCount() {
        return notifications().stream().filter(notification -> !notification.read()).count();
    }

    public void markAllRead() {
        AuthenticatedUser user = signedInUser();
        write(c -> {
            repository.markAllRead(c, user.id(), user.permissionCodes());
            return null;
        });
    }
}
