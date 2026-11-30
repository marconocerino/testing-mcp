# accounts-service

Accounts, balances and transactions for the calling user (E2-S1). Read-only. Mock data only (CLAUDE.md rule 6).

Spring Boot 4.2, Java 21 (Amazon Corretto). Port **8081** (override with `SERVER_PORT`).

```sh
./mvnw verify            # tests (API, contract, provider contract, seed data) + lint (Spotless)
./mvnw spotless:apply    # fix formatting
./mvnw spring-boot:run   # http://localhost:8081/openapi.yaml
docker build -t accounts-service .
```

No JDK 21 locally? Run Maven in a container from this folder:
`docker run --rm -v "$PWD":/src -v ~/.m2:/root/.m2 -w /src maven:3.9-amazoncorretto-21-alpine ./mvnw verify`.

## API

The contract is [`src/main/resources/static/openapi.yaml`](src/main/resources/static/openapi.yaml), served at `/openapi.yaml`. Every request needs `X-User-Id` (stand-in for SSO); optional `X-Interaction-Type: user|batch`.

| Endpoint | What |
| --- | --- |
| `GET /customers/current` | The user's name |
| `GET /connections` | Linked banks and their consent state |
| `GET /accounts`, `GET /accounts/{id}` | Accounts across all banks |
| `GET /balances`, `GET /accounts/{id}/balance` | Balances with currency and as-of time |
| `GET /accounts/{id}/transactions?from&to&limit&cursor` | Transactions, newest first, cursor paging |
| `GET /summary` | Cash, invested, owed, total, today's net change |
| `GET /spending?month=YYYY-MM` | Money out by category |

Errors are problem details with a `code`. List endpoints are partial: a bank that can't be read is listed in `unavailableConnections`.

```sh
curl -H 'X-User-Id: user-1' localhost:8081/accounts
```

## Providers

Banks are reached only through the `BankDataProvider` port (`domain/`). Today: `provider/mock/` (`accounts.provider=mock`, the default). Next: an Akoya adapter (FDX data). The port is shaped for it: connections with consent, opaque ids and cursors, batch balances, interaction type, our own error codes. See the 2026-11-27 entries in [docs/decisions.md](../../docs/decisions.md).

A new provider must:
- pass the shared contract tests (extend `BankDataProviderContract`, as `MockBankDataProviderContractTest` does);
- handle credentials, token refresh, retries and timeouts inside the adapter;
- be approved before use: with any provider other than `mock`, the service starts only if `accounts.real-data-approved=true` (`ACCOUNTS_REAL_DATA_APPROVED`), after security and compliance sign-off.

## Mock data

| User | Banks | Accounts |
| --- | --- | --- |
| `user-1` Jordan Doe | Mock National Bank, Mock Brokerage | Everyday, Savings, Trading cash, Portfolio |
| `user-2` Alex Rivera | Mock Credit Union | Checking, Rainy day fund |
| `user-3` Sam Lee | Mock National Bank, Mock Brokerage (**consent expired**) | Main checking, Savings, Rewards card (+ 2 unreadable) |

90 days of transactions up to today, generated per account and day (deterministic). The last two days are pending.
