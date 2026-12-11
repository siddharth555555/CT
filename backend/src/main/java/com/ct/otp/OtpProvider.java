package com.ct.otp;

/**
 * Sends a login code by SMS and checks it. Exactly one provider is active, picked by
 * {@code app.otp.provider} (env {@code APP_OTP_PROVIDER}): {@code dummy} for dev and tests,
 * {@code messagecentral} for production. To add another (MSG91, Firebase), write one class that
 * implements this with {@code @ConditionalOnProperty(name = "app.otp.provider", havingValue = "...")}.
 *
 * <p>Providers throw {@code ApiException(OTP_SEND_FAILED)} when they can't be reached, and
 * {@code ApiException(OTP_LIMIT_REACHED)} when the provider itself refuses for volume.
 */
public interface OtpProvider {

    /** Stored with each sent code, so a code is only ever checked by the provider that sent it. */
    String name();

    /**
     * Texts a new code to the phone.
     *
     * @param phone      normalised, e.g. +919876543210
     * @param codeLength digits in the code (4 to 8)
     * @return the provider's reference for this code, passed back to {@link #check}
     */
    String send(String phone, int codeLength);

    /** Checks a code the user typed against the code sent under {@code reference}. */
    Result check(String reference, String phone, String code);

    /** Outcome of a check. */
    enum Result {
        VALID,
        WRONG,
        /** Expired, already used or unknown at the provider: the user needs a new code. */
        EXPIRED
    }
}
