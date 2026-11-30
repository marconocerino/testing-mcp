package com.tradingapp.accounts.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AccountIdTest {

    @Test
    void roundTrips() {
        AccountId id = new AccountId("conn-1", "chk:1001");
        assertThat(AccountId.decode(id.encode())).contains(id);
    }

    @Test
    void isOpaqueToClients() {
        assertThat(new AccountId("conn-1", "chk-1001").encode()).doesNotContain("conn-1", "chk-1001");
    }

    @Test
    void rejectsGarbage() {
        assertThat(AccountId.decode("not base64!")).isEmpty();
        assertThat(AccountId.decode("Y29ubi0x")).isEmpty(); // "conn-1", no prefix
    }
}
