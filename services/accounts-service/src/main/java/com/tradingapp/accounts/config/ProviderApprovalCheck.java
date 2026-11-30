package com.tradingapp.accounts.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Refuses to start with a real bank-data provider (for example Akoya) unless the sign-off flag is
 * set. CLAUDE.md rule 6: no real bank data in any environment until security and compliance approve.
 */
@Component
public class ProviderApprovalCheck {

    public static final String MOCK = "mock";

    public ProviderApprovalCheck(
            @Value("${accounts.provider:mock}") String provider,
            @Value("${accounts.real-data-approved:false}") boolean realDataApproved) {
        check(provider, realDataApproved);
    }

    static void check(String provider, boolean realDataApproved) {
        if (!MOCK.equals(provider) && !realDataApproved) {
            throw new IllegalStateException("accounts.provider=" + provider
                    + " serves real bank data, which needs security and compliance sign-off (CLAUDE.md rule 6)."
                    + " Set accounts.real-data-approved=true only after that sign-off.");
        }
    }
}
