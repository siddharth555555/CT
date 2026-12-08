package com.ct.user;

import com.ct.common.ApiException;
import com.ct.common.PhoneNumbers;
import com.ct.config.ConfigService;
import com.ct.security.JwtService;
import com.ct.security.JwtService.IssuedToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

@Service
public class AuthService {

    private final AppUserRepository users;
    private final ConfigService configService;
    private final JwtService jwtService;

    public AuthService(AppUserRepository users, ConfigService configService, JwtService jwtService) {
        this.users = users;
        this.configService = configService;
        this.jwtService = jwtService;
    }

    /**
     * Logs in with phone + OTP. Until a real OTP provider exists, the OTP is the fixed
     * value in app_config (auth.dummy-otp). Creates the user on first login.
     */
    @Transactional
    public LoginResult login(String rawPhone, String otp, String name) {
        String phone = PhoneNumbers.normalize(rawPhone);
        if (!otpMatches(otp)) {
            throw ApiException.unauthorized("Invalid OTP");
        }
        AppUser user = users.findByPhone(phone)
                .orElseGet(() -> users.save(new AppUser(phone, blankToNull(name))));
        if (user.getName() == null && blankToNull(name) != null) {
            user.setName(name.trim());
        }
        users.flush();
        return new LoginResult(user, jwtService.issue(user));
    }

    /**
     * Signs the user out on every device by invalidating all tokens issued so far.
     */
    @Transactional
    public void logoutEverywhere(Long userId) {
        AppUser user = users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("User no longer exists"));
        user.revokeAllTokens();
    }

    private boolean otpMatches(String otp) {
        if (otp == null) {
            return false;
        }
        byte[] expected = configService.current().dummyOtp().getBytes(StandardCharsets.UTF_8);
        byte[] actual = otp.trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record LoginResult(AppUser user, IssuedToken token) {
    }
}
