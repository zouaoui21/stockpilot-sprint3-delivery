package com.stockpilot.activity;

import com.stockpilot.model.AuthenticatedUser;

/**
 * Anything that can write a line in the activity log. Services depend on this small interface rather than on the
 * concrete log service, so they stay testable and the log stays optional.
 * <p>
 * Contract: recording is best effort and must never throw. It is called after the business operation has
 * committed, so a logging failure must not turn a successful operation into an error for the user.
 */
public interface ActivityRecorder {
    /** Recorder that does nothing; the default for services that were built without a log. */
    ActivityRecorder NONE = (user, actionType, description) -> {
    };

    void record(AuthenticatedUser user, String actionType, String description);
}
