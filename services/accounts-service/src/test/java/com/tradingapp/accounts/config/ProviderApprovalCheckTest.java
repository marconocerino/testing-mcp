package com.tradingapp.accounts.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ProviderApprovalCheckTest {

    @Test
    void mockProviderNeedsNoApproval() {
        assertThatCode(() -> ProviderApprovalCheck.check("mock", false)).doesNotThrowAnyException();
    }

    @Test
    void realProviderIsRefusedWithoutSignOff() {
        assertThatThrownBy(() -> ProviderApprovalCheck.check("akoya", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rule 6");
    }

    @Test
    void realProviderStartsOnlyAfterSignOff() {
        assertThatCode(() -> ProviderApprovalCheck.check("akoya", true)).doesNotThrowAnyException();
    }
}
