# screening

Watchlist, blocklist and duplicate checks of an applicant
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-026 to FR-028,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). It takes the screening commands of `onboarding`,
answers `risk` and `review`, and lets two people of compliance change the bank's blocklist. It never
rejects a customer: it reports `CLEAR` or `HIT`.

What it does not have yet:

- The watchlist data and the core bank are the simulators behind `integration`.
- The blocklist holds identity numbers only; a person cannot be listed by name
  ([DEC-028](../../knowledge/decisions/DEC-028-screening-choices.md)).
- The thresholds in the shipped policy file are for test data: the bank has approved none.
- No console: the blocklist is changed through the API, where the approver sends their own copy of the
  list ([DEC-038](../../knowledge/decisions/DEC-038-staff-console-choices.md)).

- Base package: `com.kbi.screening`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak (service and staff tokens)
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | Screening, possible match, blocklist import, policy, record periods |
| `application.port.in` / `.out` | One inbound port per operation; the outbound ports |
| `application.service`, `application.model` | Searches, matching and the use cases |
| `adapter.in.web` / `.messaging` / `.scheduling` | REST API, Kafka listeners, upkeep jobs |
| `adapter.out.persistence` / `.client` / `.crypto` | PostgreSQL; calls to `application` and `integration`; keyed hashes |
| `adapter.out.messaging` / `.metrics` | Replay switch, metrics and trace |
| `bootstrap` | Configuration, policy file, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py screening --all   # the image in a throwaway stack
```

Repository checks that apply run from the repository root; see
[services instructions](../AGENTS.md#required-verification) and the
[integration test catalog](../../knowledge/standards/15-integration-tests.md). The service's
capabilities and the rules that do not apply to it are in
[integration-tests.json](integration-tests.json).

## Policy file

[screening-policy.yaml](src/main/resources/policy/screening-policy.yaml) holds the lowest watchlist
score that counts, with a version, an approver and an approval time. The service registers it with its
hash at start and refuses a version whose content changed. `SCREENING_POLICY` names another file.

## Standards that shape it

- [Coding](../../knowledge/standards/01-coding-standards.md) and
  [architecture standards](../../knowledge/standards/02-architecture-standards.md)
- [Database](../../knowledge/standards/05-database-standards.md),
  [messaging](../../knowledge/standards/06-messaging-standards.md) and
  [security standards](../../knowledge/standards/04-security-standards.md)
- Decisions: [DEC-016](../../knowledge/decisions/DEC-016-onboarding-service-architecture.md),
  [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md),
  [DEC-028](../../knowledge/decisions/DEC-028-screening-choices.md)
