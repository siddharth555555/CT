package com.ct.account.dto;

import java.time.Instant;

/** @param path app route to open without login, e.g. {@code #/statement/abc...}; share it with the dealer */
public record StatementLinkResponse(String token, String path, Instant expiresAt) {
}
