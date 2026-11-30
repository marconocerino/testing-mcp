# orders-service

Order preview, placement, list and cancel for the calling user (E2-S2). **Paper trading only**: no broker or exchange connection exists. Mock data only (CLAUDE.md rule 6).

Spring Boot 4.2, Java 21 (Amazon Corretto). Port **8082** (override with `SERVER_PORT`).

```sh
./mvnw verify            # tests (API and contract, verifier, paper engine) + lint (Spotless)
./mvnw spotless:apply    # fix formatting
./mvnw spring-boot:run   # http://localhost:8082/openapi.yaml
docker build -t orders-service .
```

No JDK 21 locally? Run Maven in a container from this folder:
`docker run --rm -v "$PWD":/src -v ~/.m2:/root/.m2 -w /src maven:3.9-amazoncorretto-21-alpine ./mvnw verify`.

## API

The contract is [`src/main/resources/static/openapi.yaml`](src/main/resources/static/openapi.yaml), served at `/openapi.yaml`. Every request except `GET /instruments` needs `X-User-Id` (stand-in for SSO).

| Endpoint | What |
| --- | --- |
| `GET /instruments` | The 5 mock instruments and reference prices |
| `GET /portfolio` | Paper cash, buying power, positions |
| `POST /orders/preview` | Validate and estimate; places nothing |
| `POST /orders` | Place a preview (under 2 minutes old) with an `Idempotency-Key` header |
| `GET /orders?status=`, `GET /orders/{id}` | Orders and their status |
| `DELETE /orders/{id}` | Cancel a pending or partially filled order |

Validation errors are 422 `VALIDATION_FAILED` with `errors[]`, each naming the request field. Placing and cancelling are reachable only from the locked order ticket (E4-S4); no agent or MCP tool calls them (CLAUDE.md rule 4).

```sh
curl -s -X POST localhost:8082/orders/preview -H 'X-User-Id: user-1' -H 'Content-Type: application/json' \
  -d '{"symbol":"ALPN","side":"BUY","type":"MARKET","quantity":2}'
curl -s -X POST localhost:8082/orders -H 'X-User-Id: user-1' -H 'Content-Type: application/json' \
  -H "Idempotency-Key: $(uuidgen)" -d '{"previewId":"prv_..."}'
```

## Design

- `ExecutionVenue` port: today the in-memory paper engine (`venue/paper/`), which resets on restart. Market orders fill at the reference price (up to 1,000 shares at once) during US market hours; limit orders wait until marketable and open.
- `InstrumentCatalog` port: a fixed list now, market data later.
- Validation, previews, idempotency and the verifier live in `OrderService`, so they hold whatever the venue.
- Verifier ([docs/verifier.md](../../docs/verifier.md)): place and cancel need an allowing pre-action check (deny, timeout or error stop them); preview, place and cancel are recorded as digest-only blocks. `verifier.mode=local` (default) allows everything and logs: development only, until the SDK is linked.

| Setting | Env | Default |
| --- | --- | --- |
| `orders.paper.starting-cash` | `ORDERS_PAPER_STARTING_CASH` | `10000.00` (each new user's paper account) |
| `verifier.mode` | `VERIFIER_MODE` | `local` |
| `verifier.check-timeout` | `VERIFIER_CHECK_TIMEOUT` | `2s` |

Mock users: `user-1` ($25,000 cash, ALPN/CRSL/VELO positions, an order in every status), `user-2`, `user-3`; any other id gets a fresh paper account.
