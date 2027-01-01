# provisioning

Opens the customer record and the account in the core banking system
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-035 to FR-037 and NFR-005,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). It takes the provisioning and closure commands
of `onboarding` and calls the core banking operations of `integration`. It starts only when `risk`
or `review` published an approval, `document` published the signature of the same terms and the
screening is at most 24 hours old.

What it does not have yet:

- The core banking system is the simulator behind `integration`; no real adapter exists.
- An account that is closed later, outside onboarding, is not noticed, so its record period does not
  start ([DEC-033](../../knowledge/decisions/DEC-033-provisioning-choices.md)).

- Base package: `com.kbi.provisioning`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## A request

| State | Meaning | Next |
| --- | --- | --- |
| `OPEN` | No account yet | Each delivery of the command gives one try |
| `COMPLETED` | `provisioning.account-created.v1` was published | A repeated command publishes it again |
| `EXHAUSTED` | 5 tries failed; `attempts-exhausted` was published | A new command, after an operator retry, starts again |
| `CLOSING` | Closure was asked for | Each delivery of the closure command tries to close |
| `CLOSED` | `provisioning.account-closed.v1` was published | Nothing is created any more |

A try first looks up the records of the application by its reference, then searches an existing
customer by identity number, and creates only what is missing. After a creation without a definite
answer nothing is tried for 60 seconds. The name, identity number and address are read from
`application` for the try and are not stored.

An operator reads the state, the number of tries and the last outcome with
`GET /v1/applications/{applicationId}/account-opening` before a retry or abandoning.

The outcome of each try is stored as a code: `account-created`, `not-approved`, `terms-not-signed`,
`screening-outdated`, `unavailable`, `declined`, `unreadable` or `unknown`.

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | The request and its rules, the evidence, record periods |
| `application.port.in` / `.out` | One inbound port per group of operations; the outbound ports |
| `application.service`, `application.model` | The use cases |
| `adapter.in.web` / `.messaging` / `.scheduling` | Operator API, Kafka listeners, upkeep jobs |
| `adapter.out.persistence` / `.client` | PostgreSQL; calls to `application` and `integration` |
| `adapter.out.messaging` / `.metrics` | Replay switch, metrics and trace |
| `bootstrap` | Configuration, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py provisioning --all   # the image in a throwaway stack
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
  [DEC-033](../../knowledge/decisions/DEC-033-provisioning-choices.md)
