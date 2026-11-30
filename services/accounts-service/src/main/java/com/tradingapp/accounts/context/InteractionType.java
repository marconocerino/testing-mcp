package com.tradingapp.accounts.context;

/**
 * Whether a person is waiting on the request. Banking providers treat the two differently (Akoya's
 * {@code x-akoya-interaction-type} header: {@code user} or {@code batch}), so every provider call
 * carries it.
 */
public enum InteractionType {
    USER,
    BATCH
}
