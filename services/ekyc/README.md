# ekyc

The eKYC check of an applicant
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-023 to FR-025 and FR-040,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). It takes the eKYC commands of `onboarding`,
reads what the applicant captured from `document`, asks `integration` about the chip, the national
identity record, the printed text, the face and presentation attacks, writes the chip data to
`application`, and answers `risk` and `review`. It reports `PASSED`, `INCONCLUSIVE`, `RECAPTURE` or
`FAILED`; it decides nothing about the customer.

What it does not have yet:

- The national identity system and the eKYC vendor are the simulators behind `integration`.
- The chip is checked through its security object only: the hashes of its data groups are not
  compared with it, so a changed data group under a genuine security object is not seen
  ([DEC-030](../../knowledge/decisions/DEC-030-ekyc-choices.md)).
- The text read from the card images is compared with the chip, and is not stored or written to
  `application`.
- The thresholds in the shipped policy file are for test data: the bank has approved none.
- No mobile app: the captures and the `CHIP` file format are exercised only by tests.

- Base package: `com.kbi.ekyc`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak (service tokens)
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## The CHIP file

The app uploads what it read from the chip as the file of kind `CHIP`, a JSON object with
`documentNumber`, `identityNumber`, `fullName`, `dateOfBirth`, `sex` (`F`, `M` or `X`),
`nationality` (ISO alpha-3), `permanentAddress`, `dateOfExpiry` and `securityObject` (Base64). A file
that breaks this form is an unreadable capture.

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | Captured data, the assessment, the check and its outcomes, policy, record periods |
| `application.port.in` / `.out` | One inbound port per operation; the outbound ports |
| `application.service`, `application.model` | The examination of the captures and the use cases |
| `adapter.in.web` / `.messaging` / `.scheduling` | REST API, Kafka listeners, upkeep jobs |
| `adapter.out.persistence` / `.client` | PostgreSQL; calls to `document`, `application` and `integration` |
| `adapter.out.messaging` / `.metrics` | Replay switch, metrics and trace |
| `bootstrap` | Configuration, policy file, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py ekyc --all   # the image in a throwaway stack
```

Repository checks that apply run from the repository root; see
[services instructions](../AGENTS.md#required-verification) and the
[integration test catalog](../../knowledge/standards/15-integration-tests.md). The service's
capabilities and the rules that do not apply to it are in
[integration-tests.json](integration-tests.json).

## Policy file

[ekyc-policy.yaml](src/main/resources/policy/ekyc-policy.yaml) holds the thresholds of the face
match, the presentation attack and the text reading, with a version, an approver and an approval
time. The service registers it with its hash at start and refuses a version whose content changed.
`EKYC_POLICY` names another file.

## Standards that shape it

- [Coding](../../knowledge/standards/01-coding-standards.md) and
  [architecture standards](../../knowledge/standards/02-architecture-standards.md)
- [Database](../../knowledge/standards/05-database-standards.md),
  [messaging](../../knowledge/standards/06-messaging-standards.md) and
  [security standards](../../knowledge/standards/04-security-standards.md)
- Decisions: [DEC-016](../../knowledge/decisions/DEC-016-onboarding-service-architecture.md),
  [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md),
  [DEC-030](../../knowledge/decisions/DEC-030-ekyc-choices.md)
