package com.ct.security;

import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Turns a verified JWT into an authentication. Rejects the token (401) if the user no longer exists
 * or has signed out everywhere since it was issued. Platform admins get ROLE_ADMIN.
 */
@Component
public class TokenVersionJwtConverter implements Converter<Jwt, JwtAuthenticationToken> {

    private final AppUserRepository users;

    public TokenVersionJwtConverter(AppUserRepository users) {
        this.users = users;
    }

    @Override
    public JwtAuthenticationToken convert(Jwt jwt) {
        long userId;
        try {
            userId = Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            throw new InvalidBearerTokenException("Invalid token subject");
        }
        AppUser user = users.findById(userId)
                .orElseThrow(() -> new InvalidBearerTokenException("User no longer exists"));

        Object versionClaim = jwt.getClaim(JwtService.VERSION_CLAIM);
        if (!(versionClaim instanceof Number version) || version.intValue() != user.getTokenVersion()) {
            throw new InvalidBearerTokenException("Token has been revoked");
        }

        List<GrantedAuthority> authorities = user.isAdmin()
                ? List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                : List.of();
        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }
}
