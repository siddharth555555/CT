package com.ct.user;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.PhoneNumbers;
import com.ct.otp.OtpService;
import com.ct.otp.dto.OtpSentResponse;
import com.ct.security.JwtService;
import com.ct.supplier.SupplierService;
import com.ct.user.dto.LoginRequest;
import com.ct.user.dto.LoginResponse;
import com.ct.user.dto.SendOtpRequest;
import com.ct.user.dto.SignupRequest;
import com.ct.user.dto.UpdateProfileRequest;
import com.ct.user.dto.UserResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign up, login, logout-everywhere and the current user's profile.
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
     * Texts a login code, after checking the number fits the purpose, so no SMS is spent on a number that
     * can't go on: LOGIN needs an account (joined or invited), SIGNUP needs one that hasn't joined.
     * This tells the caller whether a number has an account; the OTP send limits (per IP above all)
     * cap how many numbers anyone can probe.
     *
     * @throws ApiException ACCOUNT_NOT_FOUND or ACCOUNT_EXISTS, plus the errors of {@link OtpService#send}
     */
    @Transactional
    public OtpSentResponse sendCode(SendOtpRequest request, String clientIp) {
        return otpService.send(request.phone(), clientIp, phone -> {
            switch (request.purpose()) {
                case LOGIN -> findAccount(phone);
                case SIGNUP -> checkCanSignUp(phone);
            }
        });
    }

    /**
     * Logs in with phone + OTP and returns a token. The number must already have an account; an invited
     * person's first login makes them joined. See {@link OtpService#verify} for code errors. Doesn't roll
     * back on errors, so a wrong code is still counted.
     *
     * @throws ApiException ACCOUNT_NOT_FOUND if nobody has this number
     */
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse login(LoginRequest request) {
        String phone = PhoneNumbers.normalize(request.phone());
        AppUser user = findAccount(phone);
        otpService.verify(phone, request.otp());
        return startSession(user);
    }

    /**
     * Creates an account with a name, phone + OTP and returns a token. An invited person (added by phone,
     * never logged in) signs up into their existing account, and the name they type replaces the one they
     * were given. See {@link OtpService#verify} for code errors.
     *
     * @throws ApiException ACCOUNT_EXISTS if this number has already joined
     */
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse signup(SignupRequest request) {
        String phone = PhoneNumbers.normalize(request.phone());
        checkCanSignUp(phone);
        otpService.verify(phone, request.otp());

        String name = request.name().trim();
        AppUser user = users.findByPhone(phone).orElseGet(() -> users.save(new AppUser(phone, name)));
        user.setName(name);
        return startSession(user);
    }

    /** Sets the logged-in user's own name, e.g. an invited person who logged in without one. */
    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        AppUser user = findUser(userId);
        user.setName(request.name().trim());
        return UserResponse.from(user);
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

    private LoginResponse startSession(AppUser user) {
        user.markLoggedIn();
        supplierService.linkOnLogin(user);
        Jwt token = jwtService.issue(user);
        return new LoginResponse(token.getTokenValue(), token.getExpiresAt(), UserResponse.from(user));
    }

    private AppUser findAccount(String phone) {
        return users.findByPhone(phone)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));
    }

    private void checkCanSignUp(String phone) {
        if (users.findByPhone(phone).filter(AppUser::hasJoined).isPresent()) {
            throw new ApiException(ErrorCode.ACCOUNT_EXISTS);
        }
    }

    private AppUser findUser(Long userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
    }
}
