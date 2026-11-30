package com.tradingapp.accounts.domain;

/** A provider failure, already mapped to our {@link ProviderErrorCode}. Never carries provider payloads. */
public class ProviderException extends RuntimeException {

    private final ProviderErrorCode code;

    public ProviderException(ProviderErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ProviderErrorCode code() {
        return code;
    }
}
