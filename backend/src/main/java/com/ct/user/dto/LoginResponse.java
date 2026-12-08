package com.ct.user.dto;

import java.time.Instant;

/**
 * @param token     bearer token to send as {@code Authorization: Bearer <token>}
 * @param expiresAt when the token stops working
 */
public record LoginResponse(String token, Instant expiresAt, UserResponse user) {
}
