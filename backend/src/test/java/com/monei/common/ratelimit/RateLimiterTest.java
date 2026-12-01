package com.monei.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

    @Test
    void allowsUpToCapacityAndRejectsExtraRequests() {
        RateLimiter rateLimiter = new RateLimiter();

        assertThat(rateLimiter.hasAvailableTokens("ip:1.2.3.4")).isTrue();
        assertThat(rateLimiter.tryConsume("ip:1.2.3.4", 2, Duration.ofHours(1))).isTrue();
        assertThat(rateLimiter.hasAvailableTokens("ip:1.2.3.4")).isTrue();
        assertThat(rateLimiter.tryConsume("ip:1.2.3.4", 2, Duration.ofHours(1))).isTrue();
        assertThat(rateLimiter.hasAvailableTokens("ip:1.2.3.4")).isFalse();
        assertThat(rateLimiter.tryConsume("ip:1.2.3.4", 2, Duration.ofHours(1))).isFalse();
        assertThat(rateLimiter.tryConsume("ip:5.6.7.8", 2, Duration.ofHours(1))).isTrue();
    }
}
