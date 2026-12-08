package com.ct.common;

import java.util.regex.Pattern;

/**
 * Normalises Indian mobile numbers to {@code +91XXXXXXXXXX}, so the same person is always one user.
 */
public final class PhoneNumbers {

    /** Allowed characters in request bodies: digits, spaces, dashes and an optional leading +. */
    public static final String INPUT_REGEX = "^\\+?[0-9][0-9 -]{8,16}$";
    public static final String INPUT_MESSAGE = "must be a phone number (digits, spaces or dashes)";

    private static final Pattern INDIAN_MOBILE = Pattern.compile("[6-9]\\d{9}");

    private PhoneNumbers() {
    }

    /**
     * Accepts 9876543210, 09876543210, 919876543210 or +91 98765-43210 and returns +919876543210.
     *
     * @throws ApiException 400 if it is not a valid Indian mobile number
     */
    public static String normalize(String raw) {
        if (raw == null) {
            throw ApiException.badRequest("phone is required");
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (!INDIAN_MOBILE.matcher(digits).matches()) {
            throw ApiException.badRequest("phone must be a valid 10-digit Indian mobile number");
        }
        return "+91" + digits;
    }
}
