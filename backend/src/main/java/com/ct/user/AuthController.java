package com.ct.user;

import com.ct.otp.dto.OtpSentResponse;
import com.ct.security.CurrentUser;
import com.ct.user.dto.LoginRequest;
import com.ct.user.dto.LoginResponse;
import com.ct.user.dto.SendOtpRequest;
import com.ct.user.dto.SignupRequest;
import com.ct.user.dto.UpdateProfileRequest;
import com.ct.user.dto.UserResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign up, login and the logged-in user's own account.
 */
@RestController
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * Public. Step one of login or sign up: texts a code to the phone, once the number fits the purpose.
     * The client IP comes from the connection (or X-Forwarded-For behind a trusted proxy, see
     * server.forward-headers-strategy).
     */
    @PostMapping("/auth/otp/send")
    public OtpSentResponse sendCode(@Valid @RequestBody SendOtpRequest request, HttpServletRequest http) {
        return authService.sendCode(request, http.getRemoteAddr());
    }

    /** Public. Phone + OTP in, token out, for a number that has an account. */
    @PostMapping("/auth/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    /** Public. Name + phone + OTP in, token out, for a new (or invited) number. */
    @PostMapping("/auth/signup")
    public LoginResponse signup(@Valid @RequestBody SignupRequest request) {
        return authService.signup(request);
    }

    /** Invalidates every token this user has, on all devices. */
    @PostMapping("/auth/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll() {
        authService.logoutEverywhere(CurrentUser.id());
    }

    @GetMapping("/me")
    public UserResponse me() {
        return authService.profile(CurrentUser.id());
    }

    @PutMapping("/me")
    public UserResponse updateMe(@Valid @RequestBody UpdateProfileRequest request) {
        return authService.updateProfile(CurrentUser.id(), request);
    }
}
