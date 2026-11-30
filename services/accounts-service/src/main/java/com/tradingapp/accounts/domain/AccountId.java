package com.tradingapp.accounts.domain;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

/**
 * Our account id: opaque to clients, it maps back to (connection, provider account id). Clients
 * never see or depend on provider ids, which can change when a user re-links a bank.
 *
 * <p>v1 encodes the pair (base64url). It is not secret: ownership is checked on every request.
 * With a database, this can become a stored mapping without changing the API.
 */
public record AccountId(String connectionId, String providerAccountId) {

    private static final String PREFIX = "a1:";

    public String encode() {
        String raw = PREFIX + connectionId + ":" + providerAccountId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static Optional<AccountId> decode(String id) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(id), StandardCharsets.UTF_8);
            if (!raw.startsWith(PREFIX)) return Optional.empty();
            String rest = raw.substring(PREFIX.length());
            int colon = rest.indexOf(':');
            if (colon <= 0 || colon == rest.length() - 1) return Optional.empty();
            return Optional.of(new AccountId(rest.substring(0, colon), rest.substring(colon + 1)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
