package com.ct.otp;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.Instant;

/**
 * The login code most recently sent to one phone, plus the counts behind the send and wrong-code limits.
 * One row per phone, reused for every new code. A code works once: using it clears its reference.
 */
@Entity
@Table(name = "otp_challenge")
public class OtpChallenge extends BaseEntity {

    private static final Duration WINDOW = Duration.ofHours(1);

    @Column(name = "phone", nullable = false, updatable = false, length = 20)
    private String phone;

    @Column(name = "provider", nullable = false, length = 30)
    private String provider;

    @Column(name = "verification_ref", length = 100)
    private String verificationRef;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "window_start", nullable = false)
    private Instant windowStart;

    @Column(name = "sends_in_window", nullable = false)
    private int sendsInWindow;

    protected OtpChallenge() {
    }

    public OtpChallenge(String phone) {
        this.phone = phone;
    }

    /** Seconds left before this phone may ask for another code (0 = now). */
    long secondsUntilResend(Instant now, int resendSeconds) {
        if (sentAt == null) {
            return 0;
        }
        return Math.max(0, Duration.between(now, sentAt.plusSeconds(resendSeconds)).toSeconds());
    }

    /** Sends counted in the current hour; an hour after the first, the count starts again. */
    int sendsThisHour(Instant now) {
        return windowStart == null || !now.isBefore(windowStart.plus(WINDOW)) ? 0 : sendsInWindow;
    }

    /** Records a newly sent code; the old one stops working and the wrong-code count starts again. */
    void codeSent(String provider, String reference, Instant now, int expiryMinutes) {
        if (sendsThisHour(now) == 0) {
            windowStart = now;
            sendsInWindow = 0;
        }
        sendsInWindow++;
        this.provider = provider;
        this.verificationRef = reference;
        this.sentAt = now;
        this.expiresAt = now.plus(Duration.ofMinutes(expiryMinutes));
        this.failedAttempts = 0;
    }

    /** Whether there is an unused, unexpired code from this provider to check against. */
    boolean hasLiveCode(String provider, Instant now) {
        return verificationRef != null && this.provider.equals(provider) && now.isBefore(expiresAt);
    }

    void wrongCode() {
        failedAttempts++;
    }

    /** A code works once. */
    void used() {
        verificationRef = null;
    }

    /** The provider says the code is gone (expired or used there). */
    void expired() {
        verificationRef = null;
    }

    public String getPhone() {
        return phone;
    }

    String getVerificationRef() {
        return verificationRef;
    }

    int getFailedAttempts() {
        return failedAttempts;
    }
}
