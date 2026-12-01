package com.monei.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Emite y verifica access tokens JWT firmados con HS256 y expiración de 15 minutos.
 */
@Service
public class JwtService {

    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey secretKey;
    private final long accessTokenMinutes;
    private final Clock clock;

    public JwtService(
            @Value("${monei.jwt.secret}") String secret,
            @Value("${monei.jwt.access-token-minutes:15}") long accessTokenMinutes,
            Clock clock) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("La variable JWT_SECRET es obligatoria y debe tener al menos 32 bytes.");
        }
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("La variable JWT_SECRET debe tener al menos 32 bytes.");
        }
        this.secretKey = Keys.hmacShaKeyFor(secretBytes);
        this.accessTokenMinutes = accessTokenMinutes;
        this.clock = clock;
    }

    public String generateAccessToken(Long userId, String email) {
        return generateAccessToken(userId, email, null);
    }

    public String generateAccessToken(Long userId, String email, String familyId) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(accessTokenMinutes, ChronoUnit.MINUTES);
        var builder = Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("email", email)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(secretKey, Jwts.SIG.HS256);

        if (familyId != null && !familyId.isBlank()) {
            builder.claim("sid", familyId);
        }
        return builder.compact();
    }

    public Optional<AuthenticatedUser> parseAccessToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Jws<Claims> jws = Jwts.parser()
                    .clock(() -> Date.from(clock.instant()))
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token);

            Claims claims = jws.getPayload();
            String subject = claims.getSubject();
            String email = claims.get("email", String.class);
            if (subject == null || subject.isBlank() || email == null || email.isBlank()) {
                return Optional.empty();
            }
            Long userId = Long.parseLong(subject);
            String familyId = claims.get("sid", String.class);
            return Optional.of(new AuthenticatedUser(userId, email, familyId));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
