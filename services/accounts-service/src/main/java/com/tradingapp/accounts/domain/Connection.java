package com.tradingapp.accounts.domain;

/**
 * A user's link to one bank through the data provider (with Akoya: one provider id, one consent).
 * Connections are our data, not the provider's: we keep who linked what and the consent state.
 *
 * @param credentialRef where the provider credentials (for example a rotating refresh token) are
 *     kept in the secret store. Never the credential itself.
 */
public record Connection(
        String id,
        String userId,
        String providerId,
        String providerName,
        ConnectionStatus status,
        String credentialRef) {

    public Connection withStatus(ConnectionStatus newStatus) {
        return new Connection(id, userId, providerId, providerName, newStatus, credentialRef);
    }
}
