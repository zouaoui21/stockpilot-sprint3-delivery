package com.stockpilot.service;

/** Trimming and length checks for free-text input. */
final class Text {
    private Text() {
    }

    static String required(String value, String label, int maxLength) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            throw new BusinessRuleException(label + " is required.");
        }
        if (text.length() > maxLength) {
            throw new BusinessRuleException(label + " must be no longer than " + maxLength + " characters.");
        }
        return text;
    }

    static String optional(String value, String label, int maxLength) {
        String text = value == null ? "" : value.trim();
        if (text.length() > maxLength) {
            throw new BusinessRuleException(label + " must be no longer than " + maxLength + " characters.");
        }
        return text.isEmpty() ? null : text;
    }
}
