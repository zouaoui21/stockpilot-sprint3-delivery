package com.stockpilot.model;

import java.time.LocalDateTime;

/** One immutable line of the activity log: who did what, and when (F28). */
public record ActivityLogEntry(long id, LocalDateTime createdAt, String username, String actionType,
                               String description) {
}
