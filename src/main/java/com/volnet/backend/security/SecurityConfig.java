package com.volnet.backend.security;

import static com.volnet.backend.common.Api.*;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.volnet.backend.common.*;
import com.volnet.backend.exception.Errors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.*;
import org.springframework.web.cors.*;

import java.time.*;
import java.util.*;

import javax.crypto.spec.SecretKeySpec;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    BCryptPasswordEncoder passwords() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    SecretKeySpec key(@Value("${volnet.secret}") String value) {
        if (value.getBytes(UTF_8).length < 32)
            throw new IllegalArgumentException("JWT_SECRET requires 32+ bytes");
        return new SecretKeySpec(value.getBytes(UTF_8), "HmacSHA256");
    }

    @Bean
    JwtEncoder encoder(SecretKeySpec key) {
        return NimbusJwtEncoder.withSecretKey(key).build();
    }

    @Bean
    JwtDecoder decoder(SecretKeySpec key, Db db) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).build();
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer("volnet"),
                        jwt ->
                                jwt.getExpiresAt() != null
                                                && jwt.getExpiresAt().isAfter(db.now())
                                                && db.exists(
                                                        """
                                                        select u.id from users u join refresh_tokens r on u.id=r.userId
                                                        where u.id=? and u.enabled=1 and r.id=? and r.revoked=0 and r.expiresAt>?
                                                        and (u.guest=0 or exists(select 1 from trial_accounts t where t.userId=u.id
                                                            and t.status='APPROVED' and t.expiresAt>?))
                                                        """,
                                                        jwt.getSubject(),
                                                        jwt.getId(),
                                                        db.now(),
                                                        db.now())
                                        ? OAuth2TokenValidatorResult.success()
                                        : OAuth2TokenValidatorResult.failure(
                                                new OAuth2Error("invalid_token"))));
        return decoder;
    }

    @Bean
    SecurityFilterChain filter(
            HttpSecurity http,
            Environment environment,
            tools.jackson.databind.ObjectMapper json,
            @Value("${volnet.origins}") List<String> origins)
            throws Exception {
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "PUT", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Content-Type", "Authorization"));
        AuthenticationEntryPoint unauthorized =
                (req, res, e) -> {
                    res.setStatus(401);
                    res.setContentType("application/json");
                    res.setHeader("WWW-Authenticate", "Bearer");
                    res.getWriter()
                            .write(
                                    json.writeValueAsString(
                                            Errors.failure(
                                                    401, "Authentication required", Map.of())));
                };
        return http.csrf(c -> c.disable())
                .cors(c -> c.configurationSource(r -> cors))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> {
                    a.requestMatchers(HttpMethod.GET, "/", "/actuator/health",
                            "/actuator/health/liveness", "/livez").permitAll();
                    if (environment.matchesProfiles("dev", "test")
                            && !environment.matchesProfiles("prod")) {
                        a.requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**",
                                "/v3/api-docs", "/v3/api-docs/**").permitAll();
                    }
                    a.requestMatchers(
                                    "/api/v1/public/**",
                                    "/api/v1/auth/register",
                                    "/api/v1/auth/login",
                                    "/api/v1/auth/refresh",
                                    "/api/v1/auth/forgot-password",
                                    "/api/v1/auth/reset-password")
                            .permitAll()
                            .requestMatchers("/api/v1/**").authenticated()
                            .anyRequest().denyAll();
                })
                .exceptionHandling(e -> e.authenticationEntryPoint(unauthorized))
                .oauth2ResourceServer(o -> o.jwt(j -> {}).authenticationEntryPoint(unauthorized))
                .build();
    }
}
