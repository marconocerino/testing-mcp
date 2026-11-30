package com.tradingapp.accounts.domain;

import java.util.List;
import java.util.Optional;

/** Our record of users' bank connections. In memory for v1; a database once real providers are approved. */
public interface ConnectionRepository {

    List<Connection> findByUserId(String userId);

    Optional<Connection> findById(String connectionId);

    void updateStatus(String connectionId, ConnectionStatus status);
}
