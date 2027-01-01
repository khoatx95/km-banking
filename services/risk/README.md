# risk

The risk decision about an application
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-029 to FR-031 and FR-040,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). It takes the decision commands of `onboarding`,
reads the eKYC check from `ekyc`, the screening from `screening` and the number owner result from
`identity`, applies the approved rules, keeps what it decided from, and reports `APPROVE`, `REVIEW`
or `REJECT` with reason codes. A missing or doubtful input never gives `APPROVE`. A person under 18
or without Vietnamese citizenship is rejected.

What it does not have yet:

- The values in the shipped rule file are for test data: the bank has approved none
  ([DEC-031](../../knowledge/decisions/DEC-031-risk-choices.md)).
- A rule file is delivered as a release; there is no screen or API to propose and approve one.
- The score reads the three scores of the eKYC check only: no device, velocity or history signal.

- Base package: `com.kbi.risk`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak (service tokens)
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## Rules

| Outcome | When |
| --- | --- |
| `REJECT` | `under-age` or `not-citizen`, or a score from the reject limit of the rule file |
| `REVIEW` | `input-ekyc-missing`, `input-screening-missing`, `ekyc-inconclusive`, `screening-match`, `sim-owner-mismatch`, `sim-owner-unavailable` or `score-high` |
| `APPROVE` | None of the above |

[risk-policy.yaml](src/main/resources/policy/risk-policy.yaml) holds the comfort levels of the three
eKYC scores, the points of each and the score limits, with a version, an approver and an approval
time. The service registers it with its values and hash at start and refuses a version whose content
changed. Each decision keeps its inputs and the version, so it can be computed again from the
database. `RISK_POLICY` names another file.

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | Facts, rules, verdict, decision, record periods |
| `application.port.in` / `.out` | One inbound port per operation; the outbound ports |
| `application.service`, `application.model` | The use cases |
| `adapter.in.web` / `.messaging` / `.scheduling` | REST API, Kafka listeners, upkeep jobs |
| `adapter.out.persistence` / `.client` | PostgreSQL; calls to `ekyc`, `screening` and `identity` |
| `adapter.out.messaging` / `.metrics` | Replay switch, metrics and trace |
| `bootstrap` | Configuration, rule file, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py risk --all   # the image in a throwaway stack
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
  [DEC-031](../../knowledge/decisions/DEC-031-risk-choices.md)
