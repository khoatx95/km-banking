# identity

Phone verification, device binding, passkeys and step tokens of an applicant
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md),
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) FR-016 to FR-019,
[PRD-003](../../docs/prd/PRD-003-data-platform.md)), and the suspension of credentials, their recovery and
the check of an authentication ([SAD-005](../../docs/architecture/SAD-005-credential-recovery.md),
[PRD-005](../../docs/prd/PRD-005-credential-recovery.md)). It answers `onboarding`, the BFF, `risk`,
`notification`, `document` and staff of support, takes the commands of `onboarding`, and takes the results
of `ekyc` and `review` about a recovery.

What it does not have yet:

- **Authenticator attestation and device integrity** are not checked: a passkey is accepted with
  attestation `none`, and a device key is accepted as the app sends it
  ([DEC-027](../../knowledge/decisions/DEC-027-identity-choices.md)).
- **Login** with the passkey is not built: `identity` only checks an authentication and issues no
  token. **Console accounts** of staff are not built.
- The **wait** of a recovery does not start by itself yet: nothing reports that a channel accepted the
  message about it
  ([DEC-048](../../knowledge/decisions/DEC-048-recovery-message-sent-event.md), pending).
- The BFF, gateway and `console` parts of a recovery, and the realm role `support`, come next.
- The telecom operator and the SMS provider are the simulators behind `integration`.

- Base package: `com.kbi.identity`
- Java 21, Spring Boot, PostgreSQL, Kafka, Keycloak (service and operator tokens), WebAuthn4J
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | Code policy, verification, device binding, challenge, passkey, suspension, recovery table and rules, record periods |
| `application.port.in` / `.out` | One inbound port per operation; the outbound ports |
| `application.service`, `application.model` | Use cases and their results |
| `adapter.in.web` / `.messaging` / `.scheduling` | REST API, Kafka listeners, code sending, upkeep and recovery jobs |
| `adapter.out.persistence` / `.client` / `.crypto` | PostgreSQL and column encryption; calls to `application` and `integration`; hashes, device signatures, step token claims, WebAuthn |
| `adapter.out.messaging` / `.metrics` | Replay switch, metrics and trace |
| `bootstrap` | Configuration, security and wiring |

Contracts are in [api/openapi.yaml](api/openapi.yaml) and [api/asyncapi.yaml](api/asyncapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests (needs Docker), coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py identity --all   # the image in a throwaway stack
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
  [DEC-027](../../knowledge/decisions/DEC-027-identity-choices.md)
