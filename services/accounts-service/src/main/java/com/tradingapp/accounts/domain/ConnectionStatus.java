package com.tradingapp.accounts.domain;

/** State of the user's consent at one bank (provider). */
public enum ConnectionStatus {
    ACTIVE,
    CONSENT_EXPIRED
}
