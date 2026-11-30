package com.urlcustomdiscs.api.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Random secrets and ids. */
public final class Tokens {

    private static final SecureRandom RANDOM = new SecureRandom();
    public static final String TOKEN_PREFIX = "ucd_";

    private Tokens() {
    }

    /**
     * Secret given once to a plugin: "ucd_" + 64 hex characters (256 random bits). Letters and digits only,
     * so a double-click selects it whole (a "-" would cut the selection).
     */
    public static String newToken() {
        return TOKEN_PREFIX + randomHex(32);
    }

    /** Lowercase hex, usable in URLs and storage keys. 12 bytes: impossible to guess. */
    public static String newPublicId() {
        return randomHex(12);
    }

    public static String randomHex(int bytes) {
        byte[] value = new byte[bytes];
        RANDOM.nextBytes(value);
        return HexFormat.of().formatHex(value);
    }

    /** What the database keeps instead of the token. */
    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
