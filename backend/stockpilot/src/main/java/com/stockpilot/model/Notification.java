package com.stockpilot.model;

import java.time.LocalDateTime;

public record Notification(long id, String type, String title, String message, String referenceCode,
                           LocalDateTime createdAt, boolean read) {
}
