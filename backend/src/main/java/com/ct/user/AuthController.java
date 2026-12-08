package com.ct.user;

import com.ct.security.CurrentUser;
import com.ct.user.dto.LoginRequest;
import com.ct.user.dto.LoginResponse;
import com.ct.user.dto.UserResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Login and the logged-in user's own account.
 */
@RestController
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** Public. Phone + OTP in, token out. */
    @PostMapping("/auth/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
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
}
