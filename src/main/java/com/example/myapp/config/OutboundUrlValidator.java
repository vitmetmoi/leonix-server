package com.example.myapp.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.Locale;

@Component
public class OutboundUrlValidator {

    @Value("${app.outbound.allow-test-hosts:false}")
    private boolean allowTestHosts; // Enabled only by dev/test profiles.

    public URI requireSafeHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("Outbound URL is required");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Outbound URL is invalid", ex);
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if ((scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)))
                || host == null || host.isBlank() || !isPublicHost(host)) {
            throw new IllegalArgumentException("Outbound URL must target a public HTTP(S) host");
        }
        return uri;
    }

    public boolean isPublicHost(String host) {
        if (host == null || host.isBlank()) return false;
        String lower = host.trim().toLowerCase(Locale.ROOT);
        if (allowTestHosts && (lower.equals("localhost") || lower.endsWith(".localhost")
                || lower.endsWith(".local") || lower.endsWith(".internal")
                || lower.endsWith(".test") || lower.endsWith(".example.com"))) {
            return true;
        }
        if (lower.equals("localhost") || lower.endsWith(".localhost")
                || lower.endsWith(".local") || lower.endsWith(".internal")
                || lower.endsWith(".test") || !lower.contains(".")) {
            return false;
        }
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (isPrivate(address)) return false;
            }
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean isPrivate(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) return true;
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int a = bytes[0] & 0xff;
            int b = bytes[1] & 0xff;
            return a == 10 || (a == 172 && b >= 16 && b <= 31)
                    || (a == 192 && b == 168) || (a == 169 && b == 254)
                    || (a == 100 && b >= 64 && b <= 127) || a == 127
                    || a == 0;
        }
        if (address instanceof Inet6Address) {
            int first = bytes[0] & 0xff;
            return (first & 0xfe) == 0xfc || (first & 0xfe) == 0xfe && (bytes[1] & 0xc0) == 0x80;
        }
        return false;
    }
}
