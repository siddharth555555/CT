package com.ct.otp;

import com.ct.config.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/**
 * Sends nothing: the code is always {@code auth.dummy-otp} from app_config (123456). The default, for dev
 * and tests. Never use it on a server real people log in to; startup logs a warning while it is active.
 */
@Component
@ConditionalOnProperty(name = "app.otp.provider", havingValue = "dummy", matchIfMissing = true)
public class DummyOtpProvider implements OtpProvider {

    private static final Logger log = LoggerFactory.getLogger(DummyOtpProvider.class);

    private final ConfigService configService;

    public DummyOtpProvider(ConfigService configService) {
        this.configService = configService;
        log.warn("OTP provider is 'dummy': anyone can log in with the code from auth.dummy-otp. "
                + "Set APP_OTP_PROVIDER=messagecentral for real SMS.");
    }

    @Override
    public String name() {
        return "dummy";
    }

    @Override
    public String send(String phone, int codeLength) {
        return UUID.randomUUID().toString();
    }

    /** Constant-time comparison, so response timing doesn't reveal how much of the code matched. */
    @Override
    public Result check(String reference, String phone, String code) {
        byte[] expected = configService.dummyOtp().getBytes(StandardCharsets.UTF_8);
        byte[] actual = code.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual) ? Result.VALID : Result.WRONG;
    }
}
