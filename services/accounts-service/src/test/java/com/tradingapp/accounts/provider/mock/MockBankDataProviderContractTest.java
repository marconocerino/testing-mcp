package com.tradingapp.accounts.provider.mock;

import com.tradingapp.accounts.config.FixedClockConfig;
import com.tradingapp.accounts.domain.BankDataProvider;
import com.tradingapp.accounts.domain.BankDataProviderContract;
import com.tradingapp.accounts.domain.Connection;
import com.tradingapp.accounts.domain.ConnectionStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

class MockBankDataProviderContractTest extends BankDataProviderContract {

    private final Clock clock = Clock.fixed(FixedClockConfig.NOW, ZoneOffset.UTC);
    private final MockBankDataProvider provider = new MockBankDataProvider(clock);

    @Override
    protected BankDataProvider provider() {
        return provider;
    }

    @Override
    protected Connection activeConnection() {
        return new Connection(
                "conn-1", "user-1", "mock-national", "Mock National Bank", ConnectionStatus.ACTIVE, "ref");
    }

    @Override
    protected Connection expiredConnection() {
        return new Connection("conn-5", "user-3", "mock-brokerage", "Mock Brokerage", ConnectionStatus.ACTIVE, "ref");
    }

    @Override
    protected LocalDate today() {
        return LocalDate.now(clock);
    }
}
