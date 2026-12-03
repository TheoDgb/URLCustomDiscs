package com.urlcustomdiscs.mod.pack;

import java.net.SocketAddress;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The address each player typed to join (Paper keeps it as the "virtual host"; vanilla forgets it after the
 * handshake). Recorded by {@code ServerHandshakePacketListenerImplMixin}, taken once the player joined.
 * Keyed by the connection's remote address (IP and port, so unique per connection, even behind a proxy).
 */
public final class JoinAddresses {

    /** Connections that never finish logging in leave an entry: the oldest are dropped past this size. */
    private static final int MAX_ENTRIES = 512;

    private static final Map<SocketAddress, String> HOSTS = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<SocketAddress, String> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    private JoinAddresses() {
    }

    public static void remember(SocketAddress connection, String hostName) {
        String host = clean(hostName);
        if (connection == null || host == null) {
            return;
        }
        synchronized (HOSTS) {
            HOSTS.put(connection, host);
        }
    }

    /** The host typed by this connection, removed from the table; null if unknown. */
    public static String take(SocketAddress connection) {
        if (connection == null) {
            return null;
        }
        synchronized (HOSTS) {
            return HOSTS.remove(connection);
        }
    }

    /**
     * Mod loaders and proxies append data after a NUL character ("host\0FML3\0", BungeeCord's forwarding...),
     * and SRV records leave a final dot.
     */
    static String clean(String hostName) {
        if (hostName == null) {
            return null;
        }
        String host = hostName;
        int nul = host.indexOf('\0');
        if (nul >= 0) {
            host = host.substring(0, nul);
        }
        host = host.strip();
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        return host.isEmpty() ? null : host;
    }
}
