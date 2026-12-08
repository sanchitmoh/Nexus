package com.nexus.audit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** SHA-256 helpers for the audit chain. */
public final class Hashing {

    /** The chain's anchor: 64 zeros, used as prev_hash for a tenant's first entry. */
    public static final String GENESIS = "0".repeat(64);

    private Hashing() {
    }

    public static String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /** chain_hash = sha256(prev_hash + payload_hash). */
    public static String chainHash(String prevHash, String payloadHash) {
        return sha256Hex(prevHash + payloadHash);
    }
}
