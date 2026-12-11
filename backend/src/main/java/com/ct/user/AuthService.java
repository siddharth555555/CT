package com.ct.user;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.PhoneNumbers;
import com.ct.common.Text;
import com.ct.otp.OtpService;
import com.ct.security.JwtService;
import com.ct.supplier.SupplierService;
import com.ct.user.dto.LoginRequest;
import com.ct.user.dto.LoginResponse;
import com.ct.user.dto.UserResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login, logout-everywhere and the current user's profile.
 */
@Service
public class AuthService {

    private final AppUserRepository users;
    private final OtpService otpService;
    private final JwtService jwtService;
    private final SupplierService supplierService;

    public AuthService(AppUserRepository users, OtpService otpService, JwtService jwtService,
                       SupplierService supplierService) {
        this.users = users;
        this.otpService = otpService;
        this.jwtService = jwtService;
        this.supplierService = supplierService;
    }

    /**
     * Logs in with phone + OTP and returns a token. Creates the user on first login, and links them
     * to a supplier contact with the same phone, if one exists.
     * The code must come from {@code POST /auth/otp/send} for this phone; see {@link OtpService#verify}
     * for its errors. Doesn't roll back on those errors, so a wrong code is still counted.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse login(LoginRequest request) {
        String phone = PhoneNumbers.normalize(request.phone());
        otpService.verify(phone, request.otp());

        String name = Text.trimToNull(request.name());
        AppUser user = users.findByPhone(phone)
                .orElseGet(() -> users.save(new AppUser(phone, name)));
        if (user.getName() == null && name != null) {
            user.setName(name);
        }
        user.markLoggedIn();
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
}
