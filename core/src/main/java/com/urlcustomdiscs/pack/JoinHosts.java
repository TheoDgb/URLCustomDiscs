package com.urlcustomdiscs.pack;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * Cleans the address a player typed to join (the handshake's host name), to build the pack URL from it.
 * Clients, mod loaders and proxies may add things to it: data after a NUL character ("host\0FML3\0",
 * BungeeCord's forwarding), a final dot (SRV records)... Only the host name or IP address is kept.
 * Some clients also replace a typed IP address with the machine's network name and put the address typed in
 * a query ("my-pc.home?_o=192.168.1.19%3A25565"): the address typed is then used, as it surely works.
 */
public final class JoinHosts {

    private JoinHosts() {
    }

    /** The host name or IP address at the start of {@code typed}, null if there is none. */
    public static String clean(String typed) {
        if (typed == null) {
            return null;
        }
        String host = typed;
        int nul = host.indexOf('\0');
        if (nul >= 0) {
            host = host.substring(0, nul);
        }
        host = host.strip();
        String original = originalFromQuery(host);
        if (original != null) {
            return original;
        }
        if (host.startsWith("[")) {
            // IPv6 between brackets: [2001:db8::1]
            int end = host.indexOf(']');
            return end > 1 ? host.substring(0, end + 1) : null;
        }
        if (isIpv6(host)) {
            return host;
        }
        int end = 0;
        while (end < host.length() && isHostChar(host.charAt(end))) {
            end++;
        }
        host = host.substring(0, end);
        while (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        return host.isEmpty() ? null : host;
    }

    /** The host in a "?_o=host:port" query, cleaned, or null. */
    private static String originalFromQuery(String host) {
        int query = host.indexOf('?');
        if (query < 0) {
            return null;
        }
        for (String parameter : host.substring(query + 1).split("&")) {
            if (!parameter.startsWith("_o=")) {
                continue;
            }
            String value;
            try {
                value = URLDecoder.decode(parameter.substring(3), StandardCharsets.UTF_8).strip();
            } catch (IllegalArgumentException e) {
                return null;
            }
            if (value.isEmpty() || value.indexOf('?') >= 0) {
                return null;
            }
            // Without the port: "[2001:db8::1]:25565", or "192.168.1.19:25565" (a single colon).
            if (!value.startsWith("[") && value.indexOf(':') >= 0 && value.indexOf(':') == value.lastIndexOf(':')) {
                value = value.substring(0, value.indexOf(':'));
            }
            return clean(value);
        }
        return null;
    }

    private static boolean isHostChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                || c == '.' || c == '-' || c == '_';
    }

    /** A bare IPv6 address: hex digits and colons (at least two), maybe an embedded IPv4 and a zone. */
    private static boolean isIpv6(String host) {
        int colons = 0;
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (c == ':') {
                colons++;
            } else if (c == '%') {
                return colons >= 2 && i > 0;
            } else if (!(Character.digit(c, 16) >= 0 || c == '.')) {
                return false;
            }
        }
        return colons >= 2;
    }
}
