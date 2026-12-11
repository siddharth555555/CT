package com.ct.security;

import com.ct.config.ConfigService;
import com.ct.user.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.time.Duration;
import java.util.Arrays;

import java.util.List;

/**
 * Stateless bearer-token security.
 *
 * <ul>
 *   <li>Public paths come from {@code app_config} (auth.public-paths), checked on every request.</li>
 *   <li>Every other request needs a valid token whose version still matches the user's
 *       (so "logout everywhere" takes effect immediately).</li>
 *   <li>Project-level permissions are checked per endpoint with {@code @PreAuthorize}.</li>
 *   <li>Browsers on another origin (the hosted frontend) may call the API only if that origin is listed
 *       in {@code APP_CORS_ORIGINS}; empty means same-origin only, as in local dev behind the Vite proxy.</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   ConfigService configService,
                                                   JwtService jwtService,
                                                   AppUserRepository users,
                                                   @Qualifier("handlerExceptionResolver")
                                                   HandlerExceptionResolver exceptionResolver) throws Exception {
        RequestMatcher publicPaths = request -> configService.isPublicPath(pathOf(request));
        // Spring forwards unhandled errors to /error; keep it open so the real status is returned.
        RequestMatcher errorPage = request -> "/error".equals(pathOf(request));

        // Hand 401/403 raised inside the security filters to GlobalExceptionHandler,
        // so they get the same ErrorCode-based response as every other error.
        AuthenticationEntryPoint unauthenticated =
                (request, response, ex) -> exceptionResolver.resolveException(request, response, null, ex);
        AccessDeniedHandler forbidden =
                (request, response, ex) -> exceptionResolver.resolveException(request, response, null, ex);

        http
                .cors(cors -> {})
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(publicPaths, errorPage).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(unauthenticated)
                        .accessDeniedHandler(forbidden))
                .oauth2ResourceServer(oauth -> oauth
                        .authenticationEntryPoint(unauthenticated)
                        .accessDeniedHandler(forbidden)
                        .jwt(jwt -> jwt
                                .decoder(jwtService.decoder())
                                .jwtAuthenticationConverter(tokenVersionCheck(users))));
        return http.build();
    }

    /**
     * Origins allowed to call the API from a browser, comma-separated. Entries may use {@code *} as a
     * wildcard (e.g. a host's preview URLs). The token travels in the Authorization header, not a cookie,
     * so credentials are not allowed.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.allowed-origins:}") String origins) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOriginPatterns(Arrays.stream(origins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList());
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        cors.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }

    /**
     * Accepts a verified token only if its user still exists and its version matches the user's
     * current token version; otherwise the request gets 401.
     */
    private static Converter<Jwt, JwtAuthenticationToken> tokenVersionCheck(AppUserRepository users) {
        return jwt -> {
            long userId;
            try {
                userId = Long.parseLong(jwt.getSubject());
            } catch (NumberFormatException e) {
                throw new InvalidBearerTokenException("Invalid token subject");
            }
            int currentVersion = users.findById(userId)
                    .orElseThrow(() -> new InvalidBearerTokenException("User no longer exists"))
                    .getTokenVersion();
            Object tokenVersion = jwt.getClaim(JwtService.VERSION_CLAIM);
            if (!(tokenVersion instanceof Number version) || version.intValue() != currentVersion) {
                throw new InvalidBearerTokenException("Token has been revoked");
            }
            return new JwtAuthenticationToken(jwt, List.of(), jwt.getSubject());
        };
    }

    private static String pathOf(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
