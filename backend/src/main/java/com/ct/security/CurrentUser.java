package com.ct.security;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Optional;

/**
 * The logged-in user's id, read from the security context (the token's subject is the app_user id).
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** The user id, or empty when the request has no token (e.g. during login). */
    public static Optional<Long> idIfPresent() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken token) {
            return Optional.of(Long.valueOf(token.getName()));
        }
        return Optional.empty();
    }

    /** The user id; 401 if there is no logged-in user. */
    public static Long id() {
        return idIfPresent().orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
    }
}
