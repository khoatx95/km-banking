# audit

Keeps the audit log of the platform ([SAD-003](../../docs/architecture/SAD-003-data-platform.md),
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). It records the audit events of every service in
one hash chain, signs the last hash of each day, verifies hashes and signatures each day, finds lost
events, serves the auditor's search and the two-person legal hold, reports erasures that were not
confirmed, and removes months whose records have all ended.
Auditors and compliance people list the requests for legal holds by status, the oldest first, at
`GET /v1/legal-holds?status=` ([PRD-004](../../docs/prd/PRD-004-onboarding-channels.md) FR-022).

- Base package: `com.kbi.audit`
- Java 21, Spring Boot, PostgreSQL, Kafka, OpenBao (signing key), Keycloak (staff tokens)
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | Chain and hashes, gap progress, legal hold rules, record periods |
| `application.port.in` / `.out` | One inbound port per operation; the outbound ports |
| `application.service`, `application.model` | Use cases and their results |
| `adapter.in.web` / `.messaging` / `.scheduling` / `.cli` | REST API, Kafka listeners, scheduled jobs, the check of a restored backup |
| `adapter.out.persistence` / `.storage` / `.kms` / `.messaging` / `.metrics` | PostgreSQL, signature files, OpenBao, replay switch, metrics and trace |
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

`bootstrap.RestoreCheckApplication` is a second entry point: the restore drill runs it against a
restored backup, and it starts no web server, consumer or job.

## Standards that shape it

- [Coding](../../knowledge/standards/01-coding-standards.md) and
  [architecture standards](../../knowledge/standards/02-architecture-standards.md)
- [Database](../../knowledge/standards/05-database-standards.md),
  [messaging](../../knowledge/standards/06-messaging-standards.md) and
  [security standards](../../knowledge/standards/04-security-standards.md)
- Decisions: [DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md),
  [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md),
  [DEC-020](../../knowledge/decisions/DEC-020-onboarding-key-service.md),
  [DEC-021](../../knowledge/decisions/DEC-021-platform-implementation-choices.md),
  [DEC-022](../../knowledge/decisions/DEC-022-audit-implementation-choices.md)

## Configuration

Every secret and address comes from the environment; none has a value in the repository.

| Variable | Meaning |
| --- | --- |
| `AUDIT_DB_URL` | JDBC URL of the service's database |
| `AUDIT_DB_USERNAME`, `AUDIT_DB_PASSWORD` | Owner role, used only by the migrations |
| `AUDIT_DB_RUNTIME_USERNAME`, `AUDIT_DB_RUNTIME_PASSWORD` | Data-only role of the running service |
| `AUDIT_DB_RETENTION_PASSWORD` | Role that may remove ended months |
| `AUDIT_KAFKA_SERVERS` | Broker address |
| `AUDIT_KEY_SERVICE_URL`, `AUDIT_KEY_SERVICE_SECRET_ID` | OpenBao and the service's login |
| `AUDIT_TOKEN_ISSUER`, `AUDIT_TOKEN_KEYS_URI` | Keycloak realm that issues the staff tokens |
| `AUDIT_HOLD_SERVICES`, `AUDIT_ERASURE_SERVICES` | Services that must confirm a hold or an erasure |
| `AUDIT_FEATURES_SEARCH_ENABLED` | Turns the search API on (off by default) |
