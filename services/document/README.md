# document

Files of an application, one-time read grants and the signing of the terms
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-020 to FR-022,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)). The applicant uploads files with a step token
of `identity`; `ekyc` and `review` list them and ask for a grant; `ekyc`, `integration` and `review`
read a file with a grant that works once, for 60 seconds. On a command of `onboarding` the service has
the customer sign the terms through `integration` and keeps the signed file with its evidence.

For a recovery of credentials ([SAD-005](../../docs/architecture/SAD-005-credential-recovery.md),
[PRD-005](../../docs/prd/PRD-005-credential-recovery.md) FR-010 and FR-029) the new device uploads
`CHIP`, `PORTRAIT` and `SELFIE` files with its recovery token under
`/v1/recoveries/{recoveryId}/files`. The service asks `identity` first and takes them only while the
recovery is `STARTED` and has the consent. They use the data key of the application and are not in
its list of files. The captures of an expired or cancelled recovery are erased after 30 days, the
others with the application; a legal hold keeps both.

Content is encrypted by the service with AES-256-GCM, under a data key of its own for each
application, before it reaches the object store. The key service holds the key that wraps the data
keys. Erasing an application removes its data key first.

What it does not have yet:

- The terms in the shipped file are a placeholder: the bank's legal text replaces them.
- The signing provider is the simulator behind `integration`.
- The signed file is the text of the terms with the evidence beside it, not a signed PDF
  ([DEC-029](../../knowledge/decisions/DEC-029-document-choices.md)).
- No scan of uploaded files for malware.

- Base package: `com.kbi.document`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak, SeaweedFS (S3), OpenBao (transit)
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | File kinds, read grant, signing, terms, record periods |
| `application.port.in` / `.out` | One inbound port per operation; the outbound ports |
| `application.service`, `application.model` | Encryption of files and the use cases |
| `adapter.in.web` / `.messaging` / `.scheduling` | REST API, Kafka listeners, upkeep jobs |
| `adapter.out.persistence` / `.client` | PostgreSQL; calls to `application`, `identity` and `integration` |
| `adapter.out.crypto` / `.kms` / `.objects` | AES-256-GCM; key service; object store |
| `adapter.out.messaging` / `.metrics` | Replay switch, metrics and trace |
| `bootstrap` | Configuration, terms file, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py document --all   # the image in a throwaway stack
```

The integration tests run PostgreSQL, Kafka, SeaweedFS and OpenBao in containers. Repository checks
that apply run from the repository root; see
[services instructions](../AGENTS.md#required-verification) and the
[integration test catalog](../../knowledge/standards/15-integration-tests.md). The service's
capabilities and the rules that do not apply to it are in
[integration-tests.json](integration-tests.json).

## Terms

[terms.yaml](src/main/resources/terms/terms.yaml) lists each version of the terms with its text, its
approver and its approval time. The service registers each with the SHA-256 of its text at start and
refuses a known version with other words. `onboarding` shows the applicant the same digest, and the
service signs only a version and digest that it holds. `DOCUMENT_TERMS` names another file.

The applicant reads the text of a version with their step token at
`GET /v1/applications/{applicationId}/terms/{version}`
([PRD-004](../../docs/prd/PRD-004-onboarding-channels.md) FR-008). The answer holds the exact bytes
that are signed, so the caller can check the digest.

## Standards that shape it

- [Coding](../../knowledge/standards/01-coding-standards.md) and
  [architecture standards](../../knowledge/standards/02-architecture-standards.md)
- [Database](../../knowledge/standards/05-database-standards.md),
  [messaging](../../knowledge/standards/06-messaging-standards.md) and
  [security standards](../../knowledge/standards/04-security-standards.md)
- Decisions: [DEC-016](../../knowledge/decisions/DEC-016-onboarding-service-architecture.md),
  [DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md),
  [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md),
  [DEC-029](../../knowledge/decisions/DEC-029-document-choices.md)
