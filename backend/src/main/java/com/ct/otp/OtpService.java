package com.ct.otp;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.PhoneNumbers;
import com.ct.config.ConfigService;
import com.ct.otp.dto.OtpSentResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Consumer;

/**
 * Sends login codes through the active {@link OtpProvider} and checks them, with every limit from
 * app_config ({@code otp.*}). The provider's reference for a code stays on the server; the phone only
 * ever sees the SMS.
 *
 * <p>Limits on sending, checked in this order: the resend wait per phone, codes per phone per hour,
 * codes for the whole app per hour, codes per IP per hour. Limit on checking: {@code otp.max-attempts}
 * wrong codes, then that code is locked until a new one is sent.
 */
@Service
public class OtpService {

    private final OtpChallengeRepository challenges;
    private final OtpProvider provider;
    private final IpSendLimiter ipLimiter;
    private final ConfigService config;

    public OtpService(OtpChallengeRepository challenges, OtpProvider provider, IpSendLimiter ipLimiter,
                      ConfigService config) {
        this.challenges = challenges;
        this.provider = provider;
        this.ipLimiter = ipLimiter;
        this.config = config;
    }

    /**
     * Texts a new login code to the phone. Any earlier code for it stops working.
     *
     * @param beforeSend runs once every limit has passed and just before the SMS is sent, with the
     *                   normalised phone; throw from it to send nothing (e.g. no account for a login).
     *                   It runs after the limits so a refused number still counts toward the IP limit.
     * @throws ApiException OTP_RESEND_TOO_SOON inside the resend wait; OTP_LIMIT_REACHED past an hourly
     *                      limit (phone, app-wide or IP) or when the provider refuses for volume;
     *                      OTP_SEND_FAILED if the provider can't be reached
     */
    @Transactional
    public OtpSentResponse send(String rawPhone, String clientIp, Consumer<String> beforeSend) {
        String phone = PhoneNumbers.normalize(rawPhone);
        Instant now = Instant.now();
        OtpChallenge challenge = challenges.findByPhone(phone).orElseGet(() -> new OtpChallenge(phone));

        int resendSeconds = config.otpResendSeconds();
        if (challenge.secondsUntilResend(now, resendSeconds) > 0) {
            throw new ApiException(ErrorCode.OTP_RESEND_TOO_SOON);
        }
        if (challenge.sendsThisHour(now) >= config.otpMaxSendsPerHour()
                || challenges.countBySentAtAfter(now.minus(Duration.ofHours(1))) >= config.otpMaxSendsPerHourAll()
                || !ipLimiter.tryAcquire(clientIp, config.otpMaxSendsPerIpHour(), now)) {
            throw new ApiException(ErrorCode.OTP_LIMIT_REACHED);
        }

        beforeSend.accept(phone);
        int length = config.otpLength();
        int expiryMinutes = config.otpExpiryMinutes();
        String reference = provider.send(phone, length);
        challenge.codeSent(provider.name(), reference, now, expiryMinutes);
        challenges.save(challenge);
        return new OtpSentResponse(length, resendSeconds, expiryMinutes);
    }

    /**
     * Checks a typed code for an already normalised phone. Runs in the caller's transaction, which must
     * not roll back on {@link ApiException}, so a wrong code is still counted.
     *
     * @throws ApiException OTP_EXPIRED if no unused, unexpired code was sent; OTP_TOO_MANY_ATTEMPTS once
     *                      the wrong-code limit is hit; INVALID_OTP for a wrong code
     */
    @Transactional(noRollbackFor = ApiException.class)
    public void verify(String phone, String code) {
        Instant now = Instant.now();
        OtpChallenge challenge = challenges.findByPhone(phone)
                .filter(c -> c.hasLiveCode(provider.name(), now))
                .orElseThrow(() -> new ApiException(ErrorCode.OTP_EXPIRED));
        if (challenge.getFailedAttempts() >= config.otpMaxAttempts()) {
            throw new ApiException(ErrorCode.OTP_TOO_MANY_ATTEMPTS);
        }
        switch (provider.check(challenge.getVerificationRef(), phone, code.trim())) {
            case VALID -> challenge.used();
            case EXPIRED -> {
                challenge.expired();
                throw new ApiException(ErrorCode.OTP_EXPIRED);
            }
            case WRONG -> {
                challenge.wrongCode();
                throw new ApiException(ErrorCode.INVALID_OTP);
            }
        }
    }
}
