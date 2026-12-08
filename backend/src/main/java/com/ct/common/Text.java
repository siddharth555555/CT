package com.ct.common;

/**
 * Small text helpers shared across services.
 */
public final class Text {

    private Text() {
    }

    /** Trims the value; blank or null becomes null (used for optional names). */
    public static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
