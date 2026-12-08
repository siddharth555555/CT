package com.ct.common;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Dates as seen by users. All users are in India, so "today" is India time, not server time.
 */
public final class Dates {

    public static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private Dates() {
    }

    public static LocalDate today() {
        return LocalDate.now(INDIA);
    }
}
