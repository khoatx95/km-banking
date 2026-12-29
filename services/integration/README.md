# integration

Connects every outside system through an adapter of its own
([SAD-002](../../docs/architecture/SAD-002-integration-adapters.md),
[PRD-002](../../docs/prd/PRD-002-integration-adapters.md)): national ID, eKYC vendor, watchlist,
telco, core banking, electronic signature, push and email. No other service calls a provider. Each
operation has fixed callers, a time limit, a concurrency limit and one of five outcomes
(`SUCCEEDED`, `DECLINED`, `INVALID_REQUEST`, `UNAVAILABLE`, `OUTCOME_UNKNOWN`). An operation that is
not safe to repeat is never sent twice under one reference. No data sent to or received from a
provider is stored or logged.

- Base package: `com.kbi.integration`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak (service and operator tokens)
- Runbook: [RUNBOOK.md](RUNBOOK.md)

**Providers in this release.** Every adapter talks to the
[provider simulator](../../deploy/local/simulator/README.md); email can also use an SMTP server.
Clients for the real providers of PRD-002 are not built
([DEC-024](../../knowledge/decisions/DEC-024-integration-service-choices.md)).

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | Adapters, operations and their limits, outcomes, failures, record periods |
| `application.port.in` / `.out` | One inbound port per capability; one gateway per provider and the storage ports |
| `application.service` | The flow of every provider call, callbacks, stale operations, upkeep |
| `adapter.in.web` / `.messaging` / `.scheduling` | REST API and callbacks, Kafka listeners, scheduled jobs |
| `adapter.out.provider.lane` | Concurrency limit, total limit, retry, rate limit, circuit breaker, attempt limit |
| `adapter.out.provider.client.<adapter>` | The provider clients; a new provider is a new client here |
| `adapter.out.provider.http` / `.document` / `.security` | Provider connections, image reading, callback signatures |
| `adapter.out.persistence` / `.messaging` / `.metrics` / `.settings` | PostgreSQL and outbox, replay switch, metrics, feature flags and provider names |
| `bootstrap` | Configuration, choice of providers, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
```

Integration tests run the provider simulator as a container, so the clients and the simulator are
checked against each other. Repository checks that apply run from the repository root; see
[services instructions](../AGENTS.md#required-verification) and the
[integration test catalog](../../knowledge/standards/15-integration-tests.md).

## Adding or replacing a provider

1. Write a client that implements the adapter's client interface in
   `adapter.out.provider.client.<adapter>`. Send only the fields the operation needs, translate every answer
   to the domain result and every failure to a `Failure`.
2. Add it to the choice in `bootstrap.ProviderConfig` under a provider name.
3. Set `integration.adapters.<adapter>.provider` to the name. No other service changes.

## Standards that shape it

- [Coding](../../knowledge/standards/01-coding-standards.md) and
  [architecture standards](../../knowledge/standards/02-architecture-standards.md)
- [API](../../knowledge/standards/03-api-standards.md),
  [database](../../knowledge/standards/05-database-standards.md),
  [messaging](../../knowledge/standards/06-messaging-standards.md) and
  [security standards](../../knowledge/standards/04-security-standards.md)
- Decisions: [DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md),
  [DEC-021](../../knowledge/decisions/DEC-021-platform-implementation-choices.md),
  [DEC-024](../../knowledge/decisions/DEC-024-integration-service-choices.md)

## Configuration

Every secret and address comes from the environment; none has a value in the repository.

| Variable or property | Meaning |
| --- | --- |
| `INTEGRATION_DB_URL` | JDBC URL of the service's database |
| `INTEGRATION_DB_USERNAME`, `INTEGRATION_DB_PASSWORD` | Owner role, used only by the migrations |
| `INTEGRATION_DB_RUNTIME_USERNAME`, `INTEGRATION_DB_RUNTIME_PASSWORD` | Data-only role of the running service |
| `INTEGRATION_KAFKA_SERVERS` | Broker address |
| `INTEGRATION_TOKEN_ISSUER`, `INTEGRATION_TOKEN_KEYS_URI` | Keycloak realm that issues the tokens |
| `INTEGRATION_DOCUMENT_URL`, `INTEGRATION_TOKEN_URL`, `INTEGRATION_CLIENT_SECRET` | Where images are read, and the client this service authenticates with |
| `integration.features.<adapter>-enabled` | Feature flag of the adapter; off unless set |
| `integration.adapters.<adapter>.provider` | `simulator` (default), or `smtp` for email |
| `integration.adapters.<adapter>.url`, `.credential`, `.next-credential`, `.ssl-bundle`, `.rate-per-second` | Connection of the adapter's provider; the next credential is used when the current one is refused |
| `spring.mail.host`, `spring.mail.port` | SMTP server of the `smtp` provider |
| `integration.callback.current-key`, `.next-key` | Keys of the provider callbacks |
| `integration.lanes.<operation>.attempt-limit`, `.attempts`, `.total-limit`, `.concurrency` | Change to a limit of PRD-002 |
| `integration.breaker.*` | When the circuit breakers open and close |

## Operations and callers

| Operation | Path | Callers |
| --- | --- | --- |
| Verify chip, read identity data | `/v1/national-id/...` | `ekyc` |
| Extract text, match faces, detect attack | `/v1/ekyc-vendor/...` | `ekyc` |
| Search watchlists | `/v1/watchlist/searches` | `screening` |
| SIM owner check; SMS | `/v1/telco/...` | `identity`; `identity`, `notification` |
| Push, email | `/v1/push/messages`, `/v1/email/messages` | `notification` |
| Find customer; find by reference, create, close | `/v1/core-banking/...` | `screening`, `provisioning`; `provisioning` |
| Start signing, get evidence | `/v1/e-signature/...` | `document` |
| Signing result | `/v1/callbacks/e-signature` | The provider, by signature |
