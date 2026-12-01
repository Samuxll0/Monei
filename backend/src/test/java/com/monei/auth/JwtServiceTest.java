package com.monei.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String VALID_SECRET = "monei-unit-test-secret-with-more-than-32-bytes";

    @Test
    void rejectsMissingOrShortSecretAtStartup() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);

        assertThatThrownBy(() -> new JwtService(null, 15, clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        assertThatThrownBy(() -> new JwtService("   ", 15, clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        assertThatThrownBy(() -> new JwtService("corto-menos-de-32-bytes", 15, clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void generatesAndParsesValidTokenWithinFifteenMinutes() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));
        JwtService jwtService = new JwtService(VALID_SECRET, 15, clock);

        String token = jwtService.generateAccessToken(42L, "ana@mail.com", "family-uuid-123");

        String[] parts = token.split("\\.");
        assertThat(parts).hasSize(3);
        String headerJson = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        assertThat(headerJson).contains("\"HS256\"");

        clock.advance(Duration.ofMinutes(14));
        assertThat(jwtService.parseAccessToken(token))
                .contains(new AuthenticatedUser(42L, "ana@mail.com", "family-uuid-123"));
    }

    @Test
    void rejectsExpiredTamperedOrMalformedTokens() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));
        JwtService jwtService = new JwtService(VALID_SECRET, 15, clock);

        String token = jwtService.generateAccessToken(42L, "ana@mail.com");
        String tamperedToken = token.substring(0, token.length() - 2) + "ab";

        assertThat(jwtService.parseAccessToken(tamperedToken)).isEmpty();
        assertThat(jwtService.parseAccessToken("no-es-jwt")).isEmpty();
        assertThat(jwtService.parseAccessToken("")).isEmpty();

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertThat(jwtService.parseAccessToken(token)).isEmpty();
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        private void advance(Duration duration) {
            this.current = this.current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
