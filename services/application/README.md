# application

Keeps the consent and customer data of each onboarding application
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-013 to FR-015,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). Each change of the data is a new, encrypted version
with its source; a value read from the chip cannot be changed by the customer. The service publishes
audit events and erases the records at the end of their period, unless a legal hold keeps them.

`identity` also records here the consent to a recovery of credentials, once for each recovery and text
version ([SAD-005](../../docs/architecture/SAD-005-credential-recovery.md),
[PRD-005](../../docs/prd/PRD-005-credential-recovery.md) FR-010). The list of consents holds those of
onboarding only.

- Base package: `com.kbi.application`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak (service and operator tokens)
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | Data sources and their precedence, field shapes, record periods |
| `application.port.in` / `.out` | One inbound port per operation; the outbound ports |
| `application.service`, `application.model` | Use cases and their results |
| `adapter.in.web` / `.messaging` / `.scheduling` | REST API, Kafka listeners, scheduled jobs |
| `adapter.out.persistence` / `.messaging` / `.metrics` | PostgreSQL and encryption, replay switch, metrics and trace |
| `bootstrap` | Configuration, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
```

Repository checks that apply run from the repository root; see
[services instructions](../AGENTS.md#required-verification) and the
[integration test catalog](../../knowledge/standards/15-integration-tests.md). The service's
capabilities and the rules that do not apply to it are in
[integration-tests.json](integration-tests.json).

## Standards that shape it

- [Coding](../../knowledge/standards/01-coding-standards.md) and
  [architecture standards](../../knowledge/standards/02-architecture-standards.md)
- [Database](../../knowledge/standards/05-database-standards.md),
  [messaging](../../knowledge/standards/06-messaging-standards.md) and
  [security standards](../../knowledge/standards/04-security-standards.md)
- Decisions: [DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md),
  [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md),
  [DEC-021](../../knowledge/decisions/DEC-021-platform-implementation-choices.md),
  [DEC-023](../../knowledge/decisions/DEC-023-application-service-choices.md)

## Configuration

Every secret and address comes from the environment; none has a value in the repository.

| Variable | Meaning |
| --- | --- |
| `APPLICATION_DB_URL` | JDBC URL of the service's database |
| `APPLICATION_DB_USERNAME`, `APPLICATION_DB_PASSWORD` | Owner role, used only by the migrations |
| `APPLICATION_DB_RUNTIME_USERNAME`, `APPLICATION_DB_RUNTIME_PASSWORD` | Data-only role of the running service |
| `APPLICATION_KAFKA_SERVERS` | Broker address |
| `APPLICATION_TOKEN_ISSUER`, `APPLICATION_TOKEN_KEYS_URI` | Keycloak realm that issues the tokens |
| `APPLICATION_DATA_KEY`, `APPLICATION_DATA_KEY_VERSION` | Key of the encrypted columns (Base64, 256 bits) and its version |
| `APPLICATION_FINGERPRINT_KEY` | Key of the request digests (Base64, 256 bits) |
