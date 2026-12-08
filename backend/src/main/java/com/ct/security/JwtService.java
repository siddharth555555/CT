package com.ct.security;

import com.ct.config.ConfigService;
import com.ct.user.AppUser;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

/**
 * Issues and verifies HS256 login tokens.
 *
 * <p>Claims: {@code sub} = app_user id, {@code ver} = the user's token version at login.
 * The signing secret comes from the {@code APP_JWT_SECRET} environment variable.
 */
@Service
public class JwtService {

    static final String VERSION_CLAIM = "ver";
    private static final String ISSUER = "ct";
    private static final int MIN_SECRET_LENGTH = 32;

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final ConfigService configService;

    public JwtService(@Value("${app.jwt.secret}") String secret, ConfigService configService) {
        if (secret == null || secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException(
                    "APP_JWT_SECRET must be set to at least " + MIN_SECRET_LENGTH + " characters");
        }
        SecretKey key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        this.configService = configService;
    }

    /** Creates a signed token for the user, valid for {@code auth.token-ttl-days}. */
    public Jwt issue(AppUser user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId()))
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofDays(configService.tokenTtlDays())))
                .claim(VERSION_CLAIM, user.getTokenVersion())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims));
    }

    /** Verifies signature and expiry. Used by Spring Security for every request with a bearer token. */
    public JwtDecoder decoder() {
        return decoder;
    }
}
