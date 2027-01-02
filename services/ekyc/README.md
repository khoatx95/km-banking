# ekyc

The eKYC check of an applicant
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-023 to FR-025 and FR-040,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). It takes the eKYC commands of `onboarding`,
reads what the applicant captured from `document`, asks `integration` about the chip, the national
identity record, the printed text, the face and presentation attacks, writes the chip data to
`application`, and answers `risk` and `review`. It reports `PASSED`, `INCONCLUSIVE`, `RECAPTURE` or
`FAILED`; it decides nothing about the customer.

It also checks the captures of a recovery of credentials
([SAD-005](../../docs/architecture/SAD-005-credential-recovery.md),
[PRD-005](../../docs/prd/PRD-005-credential-recovery.md) FR-011 to FR-014) on a command of
`identity`: the chip as for onboarding, the expiry of the card, its identity number against the one
of the account, liveness, and the new selfie against both the portrait of the chip and the selfie of
the onboarding. It answers with `ekyc.recovery-checked.v1`, fails after the third capture without a
pass and changes no customer data. The checks of an expired or cancelled recovery are erased after 30
days, the others with the application; a legal hold keeps both.

What it does not have yet:

- The national identity system and the eKYC vendor are the simulators behind `integration`.
- The data groups and the security object of the chip are in the synthetic form of
  [DEC-047](../../knowledge/decisions/DEC-047-credential-recovery-implementation.md): a real card
  needs its own parsing.
- The text read from the card images is compared with the chip, and is not stored or written to
  `application`.
- The thresholds in the shipped policy file are for test data: the bank has approved none.
- No mobile app: the captures and the `CHIP` file format are exercised only by tests.

- Base package: `com.kbi.ekyc`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak (service tokens)
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## The CHIP file

The app uploads what it read from the chip as the file of kind `CHIP`, a JSON object with
`securityObject` (Base64) and `dataGroups`, an object from the group number to the Base64 of the
bytes of that group. Group 2 holds the portrait. Group 13 is a JSON object with `documentNumber`,
`identityNumber`, `fullName`, `dateOfBirth`, `sex` (`F`, `M` or `X`), `nationality` (ISO alpha-3),
`permanentAddress` and `dateOfExpiry`. A file that breaks this form is an unreadable capture, and one
without data groups counts as not captured.

`integration` verifies the security object and returns the signed hashes. Nothing of the file is used
unless every group has its hash and the uploaded portrait file is group 2.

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
match, the presentation attack and the text reading, and those of the two face matches of a recovery,
with a version, an approver and an approval time. The service registers it with its hash at start and refuses a version whose content changed.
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
