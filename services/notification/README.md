# notification

Sends push, SMS and email messages about applications, and about the suspension and recovery of
their credentials ([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[SAD-005](../../docs/architecture/SAD-005-credential-recovery.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-038 and FR-039,
[PRD-005](../../docs/prd/PRD-005-credential-recovery.md) FR-024 to FR-026,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). It follows what `onboarding` and `identity`
publish and calls the messaging operations of `integration`. A failed message changes nothing in
the application or recovery.

What it does not have yet:

- The push, SMS and email providers are the simulators behind `integration`.
- The texts are English placeholders that wait for the bank's wording.
- The app and the BFF do not exist, so nobody registers a device token or confirms a push message
  outside the tests ([DEC-034](../../knowledge/decisions/DEC-034-notification-choices.md)).

## Messages

| Status of the application | Push | SMS | Email |
| --- | --- | --- | --- |
| `SIGNING_PENDING`, or back to `DRAFT` | at once | after 5 minutes without receipt | no |
| `COMPLETED`, `REJECTED`, `EXPIRED`, `CANCELLED`, `FAILED` | at once | after 5 minutes without receipt | at once, if an address was given |

| Credentials suspended; recovery `STARTED` (the first time), `WAITING`, `COMPLETED`, `REJECTED`, `CANCELLED` | at once | at once | at once, if an address was given |

A message about the credentials does not wait for the app to confirm the push message. A message
about a wait that no channel accepted is sent again as a new message each hour, as long as the
recovery waits, because only an accepted one starts the 24 hours. The new device of a recovery tells
its push target with its recovery token (`PUT /v1/recoveries/{recoveryId}/push-target`); it is used
only from `COMPLETED` on, and the earlier target is deleted then.

A channel is tried at most 3 times, 1 minute apart, only when nothing can have reached the customer;
a push message is also repeated after an unknown outcome. Each try ends as `SENT`, `UNAVAILABLE`,
`UNKNOWN_OUTCOME`, `REFUSED` or `NO_TARGET`; a confirmed push message marks the pending SMS
`RECEIVED`. The verified number is read from `identity` and the email address from `application`
for each try; neither is stored.

## Service details

- Base package: `com.kbi.notification`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | Which change needs which message, when a channel is tried, record periods |
| `application.port.in` / `.out` | One inbound port per group of operations; the outbound ports |
| `application.service`, `application.model` | The use cases |
| `adapter.in.web` / `.messaging` / `.scheduling` | App and operator API, Kafka listeners, dispatcher and upkeep jobs |
| `adapter.out.persistence` / `.client` | PostgreSQL; calls to `identity`, `application` and `integration` |
| `adapter.out.messaging` / `.metrics` | Events and replay switch; metrics and trace |
| `bootstrap` | Configuration, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py notification --all   # the image in a throwaway stack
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
  [DEC-034](../../knowledge/decisions/DEC-034-notification-choices.md)
