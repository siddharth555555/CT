package com.ct.common;

import java.util.Locale;
import java.util.Set;

/**
 * Checks user-supplied codes (supply items, project attribute names) against a list from config.
 */
public final class Codes {

    private Codes() {
    }

    /**
     * Trims and upper-cases a code, then checks it is allowed.
     *
     * @throws ApiException with {@code error} if the code is not in {@code allowed}
     */
    public static String require(String value, Set<String> allowed, ErrorCode error) {
        String code = value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(code)) {
            throw new ApiException(error);
        }
        return code;
    }
}
