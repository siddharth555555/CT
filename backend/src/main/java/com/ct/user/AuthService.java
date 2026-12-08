package com.ct.user;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.PhoneNumbers;
import com.ct.config.ConfigService;
import com.ct.security.JwtService;
import com.ct.supplier.SupplierService;
import com.ct.user.dto.LoginRequest;
import com.ct.user.dto.LoginResponse;
import com.ct.user.dto.UserResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Login, logout-everywhere and the current user's profile.
 */
@Service
public class AuthService {

    private final AppUserRepository users;
    private final ConfigService configService;
    private final JwtService jwtService;
    private final SupplierService supplierService;

    public AuthService(AppUserRepository users, ConfigService configService, JwtService jwtService,
                       SupplierService supplierService) {
        this.users = users;
        this.configService = configService;
        this.jwtService = jwtService;
        this.supplierService = supplierService;
    }

    /**
     * Logs in with phone + OTP and returns a token. Creates the user on first login, and links them
     * to a supplier contact with the same phone, if one exists.
     * Until a real OTP provider exists, the only accepted OTP is {@code auth.dummy-otp}.
     */
    @Transactional
    public LoginResponse login(LoginRequest request) {
        String phone = PhoneNumbers.normalize(request.phone());
        if (!otpMatches(request.otp())) {
            throw new ApiException(ErrorCode.INVALID_OTP);
        }

        String name = trimToNull(request.name());
        AppUser user = users.findByPhone(phone)
                .orElseGet(() -> users.save(new AppUser(phone, name)));
        if (user.getName() == null && name != null) {
            user.setName(name);
        }
        supplierService.linkOnLogin(user);

        Jwt token = jwtService.issue(user);
        return new LoginResponse(token.getTokenValue(), token.getExpiresAt(), UserResponse.from(user));
    }

    /** Signs the user out on every device by invalidating all tokens issued so far. */
    @Transactional
    public void logoutEverywhere(Long userId) {
        findUser(userId).revokeAllTokens();
    }

    @Transactional(readOnly = true)
    public UserResponse profile(Long userId) {
        return UserResponse.from(findUser(userId));
    }

    private AppUser findUser(Long userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
    }

    /** Constant-time comparison, so response timing doesn't reveal how much of the OTP matched. */
    private boolean otpMatches(String otp) {
        byte[] expected = configService.dummyOtp().getBytes(StandardCharsets.UTF_8);
        byte[] actual = otp.trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
