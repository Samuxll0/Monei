package com.monei.auth;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Trunca direcciones IP antes de persistirlas (/24 en IPv4 y /48 en IPv6) para minimizar huella personal.
 */
@Component
public class IpTruncator {

    private static final Pattern IP_LITERAL_PATTERN = Pattern.compile("^[0-9a-fA-F:.]+$");

    public String truncate(String rawIp) {
        if (rawIp == null || rawIp.isBlank()) {
            return null;
        }
        String candidate = sanitizeCandidate(rawIp);
        if (candidate == null || !IP_LITERAL_PATTERN.matcher(candidate).matches()) {
            return null;
        }
        try {
            InetAddress address = InetAddress.getByName(candidate);
            if (address instanceof Inet4Address ipv4) {
                byte[] bytes = ipv4.getAddress();
                return (bytes[0] & 0xFF) + "." + (bytes[1] & 0xFF) + "." + (bytes[2] & 0xFF) + ".0/24";
            }
            if (address instanceof Inet6Address ipv6) {
                byte[] bytes = ipv6.getAddress();
                int h0 = ((bytes[0] & 0xFF) << 8) | (bytes[1] & 0xFF);
                int h1 = ((bytes[2] & 0xFF) << 8) | (bytes[3] & 0xFF);
                int h2 = ((bytes[4] & 0xFF) << 8) | (bytes[5] & 0xFF);
                return Integer.toHexString(h0)
                        + ":" + Integer.toHexString(h1)
                        + ":" + Integer.toHexString(h2)
                        + "::/48";
            }
            return null;
        } catch (UnknownHostException ex) {
            return null;
        }
    }

    private String sanitizeCandidate(String rawIp) {
        String value = rawIp.trim();
        if (value.startsWith("[")) {
            int closingBracket = value.indexOf(']');
            if (closingBracket > 1) {
                value = value.substring(1, closingBracket);
            }
        }
        int scopeSeparator = value.indexOf('%');
        if (scopeSeparator >= 0) {
            value = value.substring(0, scopeSeparator);
        }
        // Solo retira :puerto cuando hay exactamente un ':' (IPv4:puerto).
        int firstColon = value.indexOf(':');
        if (firstColon > 0 && value.indexOf(':', firstColon + 1) < 0) {
            value = value.substring(0, firstColon);
        }
        return value.isBlank() ? null : value;
    }
}
