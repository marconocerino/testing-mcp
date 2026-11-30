package com.tradingapp.accounts.provider.mock;

import com.tradingapp.accounts.domain.Connection;
import com.tradingapp.accounts.domain.ConnectionRepository;
import com.tradingapp.accounts.domain.ConnectionStatus;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Connections in memory, seeded with the mock users' banks. All start ACTIVE, as our records would
 * before we next call the bank; the service marks one CONSENT_EXPIRED when the provider says so.
 * Replaced by a database-backed repository when a real provider is approved.
 */
@Component
public class InMemoryConnectionRepository implements ConnectionRepository {

    private final Map<String, Connection> connections = new ConcurrentHashMap<>(MockBankData.CONNECTIONS.stream()
            .map(c -> new Connection(
                    c.connectionId(),
                    c.userId(),
                    c.providerId(),
                    c.providerName(),
                    ConnectionStatus.ACTIVE,
                    "secret://bank-connections/" + c.connectionId()))
            .collect(Collectors.toMap(Connection::id, Function.identity())));

    @Override
    public List<Connection> findByUserId(String userId) {
        return connections.values().stream()
                .filter(c -> c.userId().equals(userId))
                .sorted((a, b) -> a.id().compareTo(b.id()))
                .toList();
    }

    @Override
    public Optional<Connection> findById(String connectionId) {
        return Optional.ofNullable(connections.get(connectionId));
    }

    @Override
    public void updateStatus(String connectionId, ConnectionStatus status) {
        connections.computeIfPresent(connectionId, (id, c) -> c.withStatus(status));
    }
}
