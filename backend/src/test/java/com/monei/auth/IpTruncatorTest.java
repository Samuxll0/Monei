package com.monei.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IpTruncatorTest {

    private final IpTruncator truncator = new IpTruncator();

    @Test
    void truncatesIpv4ToSlash24() {
        assertThat(truncator.truncate("192.168.1.45")).isEqualTo("192.168.1.0/24");
        assertThat(truncator.truncate("10.0.25.99:54321")).isEqualTo("10.0.25.0/24");
    }

    @Test
    void truncatesIpv6ToSlash48() {
        assertThat(truncator.truncate("2001:db8:85a3:1234::1")).isEqualTo("2001:db8:85a3::/48");
        assertThat(truncator.truncate("[2001:0db8:0001:abcd::5%eth0]")).isEqualTo("2001:db8:1::/48");
    }

    @Test
    void returnsNullForEmptyOrInvalidValues() {
        assertThat(truncator.truncate(null)).isNull();
        assertThat(truncator.truncate("   ")).isNull();
        assertThat(truncator.truncate("not-an-ip.example.com")).isNull();
    }
}
