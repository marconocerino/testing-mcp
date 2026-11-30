package com.tradingapp.orders.verifier;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** SHA-256 digests of the values a block is about, so blocks never hold the values themselves. */
public final class Digests {

    private Digests() {}

    public static String of(Object... parts) {
        StringBuilder canonical = new StringBuilder();
        for (Object p : parts) canonical.append(p == null ? "" : p.toString()).append('\u001f');
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return "sha256:" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
