# onboarding

The workflow of each account-opening application
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-001 to FR-012,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). It is the only writer of the application status:
a saga orchestrator with its own state machine. Each change commits with its timer, its command and
its audit entry in one transaction.

## Workflow versions

An application keeps the version it started with. In version 1 the signature is asked for as soon
as the application is approved. In version 2, with `ONBOARDING_TERMS_ACCEPTANCE`, the customer
first reads and accepts the terms: the signature is asked for at the acceptance, with the accepted
version and digest, and the 7-day limit goes on
([PRD-004](../../docs/prd/PRD-004-onboarding-channels.md) FR-010 to FR-012,
[SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md#from-approval-to-signature)). The
next action is `SIGN_TERMS` until then, and `WAIT` after it or in version 1.

Operators list the applications in `MANUAL_RECOVERY` at `GET /v1/applications?status=MANUAL_RECOVERY`.

## Status

The services that carry most steps (`document`, `ekyc`, `screening`, `risk`, `review`,
`provisioning`, `notification`) are not built. Starting an application is therefore off unless
`ONBOARDING_NEW_APPLICATIONS` is `true`, and no journey runs end to end.

- Base package: `com.kbi.onboarding`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak (service and operator tokens), step tokens of
  `identity`
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | The state machine: transition table by version, steps, timers, resend schedule, neutral reasons, record periods |
| `application.port.in` / `.out` | One inbound port per operation; the outbound ports |
| `application.service`, `application.model` | Use cases and their results |
| `adapter.in.web` / `.messaging` / `.scheduling` | REST API, Kafka listeners, timer and upkeep jobs |
| `adapter.out.persistence` / `.client` / `.messaging` / `.metrics` | PostgreSQL, calls to `identity` and `application`, replay switch, metrics and trace |
| `bootstrap` | Configuration, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml). The
API of [`identity`](../identity/README.md) that this service calls follows what was fixed here, as do
the result events read from services that are not built
([DEC-025](../../knowledge/decisions/DEC-025-onboarding-orchestrator-choices.md)).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py onboarding --all   # the image in a throwaway stack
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
- Decisions: [DEC-016](../../knowledge/decisions/DEC-016-onboarding-service-architecture.md),
  [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md),
  [DEC-021](../../knowledge/decisions/DEC-021-platform-implementation-choices.md),
  [DEC-025](../../knowledge/decisions/DEC-025-onboarding-orchestrator-choices.md)

## Configuration

Every secret and address comes from the environment; no secret has a value in the repository.

| Variable | Meaning |
| --- | --- |
| `ONBOARDING_DB_URL` | JDBC URL of the service's database |
| `ONBOARDING_DB_USERNAME`, `ONBOARDING_DB_PASSWORD` | Owner role, used only by the migrations |
| `ONBOARDING_DB_RUNTIME_USERNAME`, `ONBOARDING_DB_RUNTIME_PASSWORD` | Data-only role of the running service |
| `ONBOARDING_KAFKA_SERVERS` | Broker address |
| `ONBOARDING_TOKEN_ISSUER`, `ONBOARDING_TOKEN_KEYS_URI` | Keycloak realm that issues service and staff tokens |
| `ONBOARDING_STEP_TOKEN_ISSUER`, `ONBOARDING_STEP_TOKEN_KEYS_URI` | Issuer and keys of the customer's step tokens (`identity`) |
| `ONBOARDING_TOKEN_URL`, `ONBOARDING_CLIENT_SECRET` | Client credentials of the calls to other services |
| `ONBOARDING_IDENTITY_URL`, `ONBOARDING_APPLICATION_URL` | The services it calls |
| `ONBOARDING_TERMS_VERSION`, `ONBOARDING_TERMS_DIGEST` | The terms a customer signs now: version and SHA-256 |
| `ONBOARDING_NEW_APPLICATIONS` | `true` to accept new applications; default `false` |
| `ONBOARDING_TERMS_ACCEPTANCE` | `true` to start new applications with workflow version 2; default `false` |
