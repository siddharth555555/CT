package com.ct.security;

import com.ct.common.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Optional;

/**
 * Reads the logged-in user's id from the security context. The JWT subject is the app_user id.
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static Optional<Long> idIfPresent() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken token) {
            return Optional.of(Long.valueOf(token.getName()));
        }
        return Optional.empty();
    }

    public static Long id() {
        return idIfPresent().orElseThrow(() -> ApiException.unauthorized("Not logged in"));
    }
}
