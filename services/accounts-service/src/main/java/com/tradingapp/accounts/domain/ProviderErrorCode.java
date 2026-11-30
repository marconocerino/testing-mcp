package com.tradingapp.accounts.domain;

/** What went wrong at the provider, in our terms. Adapters map provider errors to these. */
public enum ProviderErrorCode {
    /** Consent expired or revoked (Akoya: the refresh token was refused). The user must reconnect. */
    CONSENT_EXPIRED,
    /** The provider or the bank behind it is down or timed out. */
    PROVIDER_UNAVAILABLE,
    /** Too many requests to the provider. */
    RATE_LIMITED,
    /** The provider doesn't know this account. */
    ACCOUNT_NOT_FOUND
}
