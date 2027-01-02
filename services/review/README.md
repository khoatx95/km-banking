# review

Case review by two people
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-032 to FR-034 and NFR-009,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). It takes the review commands of `onboarding`,
queues one case for each, lets one reviewer at a time hold it, and reports the outcome only when a
second person confirmed what the first proposed.

It does the same for a recovery of credentials
([SAD-005](../../docs/architecture/SAD-005-credential-recovery.md),
[PRD-005](../../docs/prd/PRD-005-credential-recovery.md) FR-018) on a command of `identity`. The case
is marked `RECOVERY`, names the reasons and an objection if there is one, and shows the new selfie
and that of the onboarding, each opening audited; it opens no other file and no identity. A new
command about the same recovery closes the case that still waits, as does the end of the recovery.
The outcome goes to `review.recovery-decided.v1`, which nothing that opens accounts reads. The cases
of an expired or cancelled recovery are erased after 30 days, the others with the application; a
legal hold keeps both.

What it does not have yet:

- No review console: staff reach the API with a token of the role `reviewer`. The second factor at
  sign-in is a setting of the identity provider and is not configured in the local stack.
- Public holidays are not known: working time is Monday to Friday, 08:00 to 17:00 in Vietnam
  ([DEC-032](../../knowledge/decisions/DEC-032-review-choices.md)).
- The identity number is read from data group 13 of the chip file of the applicant, because `review` is not a reader
  of `application` (SAD-001 REST).

- Base package: `com.kbi.review`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## A case

| Status | Meaning | Next |
| --- | --- | --- |
| `OPEN` | Waits for a proposal | The reviewer who holds it proposes an outcome and a reason |
| `PROPOSED` | Waits for a second person | Who holds it confirms, which decides it, or does not agree, which opens it again |
| `DECIDED` | `review.case-decided.v1`, or `review.recovery-decided.v1` for a recovery, was published | Nothing |
| `CLOSED` | The application or recovery ended, or a newer command replaced the case | Nothing |

The proposer can neither take the case again nor confirm (HTTP 403). The reason is a code, which also
names the outcome:

| Outcome | Reasons |
| --- | --- |
| `APPROVE` | `identity-confirmed`, `false-positive-match`, `number-owner-explained` |
| `REJECT` | `sanctions-match-confirmed`, `identity-not-confirmed`, `suspected-fraud` |
| `MORE_INFORMATION` | `image-unreadable`, `information-inconsistent` |

The queue shows cases with a screening match first, then the oldest. A case shows the risk decision,
the eKYC and screening findings and the list of files. The identity number is masked and images are
not included: each is opened by a request of its own, by the reviewer who holds the case, and the
audit entry is committed before the value is read.

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | The case and its rules, reasons, working time, record periods |
| `application.port.in` / `.out` | One inbound port per group of operations; the outbound ports |
| `application.service`, `application.model` | The use cases |
| `adapter.in.web` / `.messaging` / `.scheduling` | REST API, Kafka listeners, upkeep jobs |
| `adapter.out.persistence` / `.client` | PostgreSQL; calls to `risk`, `ekyc`, `screening` and `document` |
| `adapter.out.messaging` / `.metrics` | Replay switch, metrics and trace |
| `bootstrap` | Configuration, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py review --all   # the image in a throwaway stack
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
  [DEC-032](../../knowledge/decisions/DEC-032-review-choices.md)
