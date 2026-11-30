package com.tradingapp.accounts.domain;

import com.tradingapp.accounts.context.RequestContext;
import java.util.List;

/**
 * The port to a bank-data provider. v1 ships a mock ({@code provider/mock}); a later adapter
 * implements the same interface for Akoya (FDX data). Nothing outside the adapter sees provider
 * formats, ids, tokens or errors.
 *
 * <p>Adapter responsibilities, so callers never deal with them:
 *
 * <ul>
 *   <li>credentials: fetch them through {@link Connection#credentialRef()}, refresh short-lived
 *       tokens, store rotated refresh tokens back in the secret store;
 *   <li>errors: throw {@link ProviderException} with our {@link ProviderErrorCode}; a refused
 *       refresh becomes {@link ProviderErrorCode#CONSENT_EXPIRED};
 *   <li>resilience: timeouts, retries and a circuit breaker around the provider's API;
 *   <li>mapping: provider categories, types and signs to our normalized model;
 *   <li>interaction type: pass {@link RequestContext#interactionType()} on (Akoya requires it).
 * </ul>
 *
 * <p>Every implementation must pass the shared contract tests ({@code BankDataProviderContract}).
 */
public interface BankDataProvider {

    /** The account holder at this connection's bank. */
    Customer customer(RequestContext context, Connection connection);

    /** Every account the user shared through this connection. */
    List<ProviderAccount> accounts(RequestContext context, Connection connection);

    /** Balances for several accounts of one connection in one call (Akoya's balances are per provider). */
    List<ProviderBalance> balances(RequestContext context, Connection connection, List<String> providerAccountIds);

    /** One page of an account's transactions, newest first. */
    TransactionPage transactions(
            RequestContext context, Connection connection, String providerAccountId, TransactionQuery query);
}
