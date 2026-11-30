package com.tradingapp.accounts.domain;

/** Pending transactions are not in the current balance yet and have no posted date. */
public enum TransactionStatus {
    PENDING,
    POSTED
}
