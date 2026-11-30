package com.tradingapp.accounts.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Optional;

/**
 * Our opaque paging cursor. It wraps the provider's own page token (the mock's offset; Akoya's
 * next link) and the query it belongs to, so a cursor can't be replayed against another account or
 * date window, which providers reject or answer with gaps.
 */
record TransactionCursor(String accountId, LocalDate from, LocalDate to, String pageToken) {

    private static final String SEP = "\n";

    String encode() {
        String raw = String.join(SEP, "c1", accountId, from.toString(), to.toString(), pageToken);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    static Optional<TransactionCursor> decode(String cursor) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split(SEP, -1);
            if (parts.length != 5 || !parts[0].equals("c1")) return Optional.empty();
            return Optional.of(
                    new TransactionCursor(parts[1], LocalDate.parse(parts[2]), LocalDate.parse(parts[3]), parts[4]));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
