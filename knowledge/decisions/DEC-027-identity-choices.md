# DEC-027: Implementation choices of the identity service

## What

Choices that building the `identity` service needed and that
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) and
[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-021 (Timeout / Retry)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none. It replaces the `identity` stand-in of
  [DEC-025](DEC-025-onboarding-orchestrator-choices.md) in the local stack

## Why

PRD-001 FR-016 to FR-019 and SAD-001 give the code limits, the device binding, the passkey rules and
the operations of `identity`. They do not fix the algorithms, how a code is sent, what a passkey
registration accepts, what is kept, or how the other services are called.

## Where

`services/identity/`, `deploy/local/compose.yaml`, `scripts/deliver-local.py`, the dependency policy
and the duplication settings of SonarQube.

## When

Release 0.1.0 of `identity`. Revisit attestation and device integrity when the mobile app exists, and
login when a requirement for it is approved.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its suggestion
and to record the decisions. The tables hold what Claude chose.

### Codes, devices and passkeys

| Topic | Choice | Reason |
|---|---|---|
| Code storage | HMAC-SHA-256 with a key outside the database, of the verification ID and the code; numbers are hashed the same way | FR-016 asks for a keyed hash; a copy of the database alone does not give codes or numbers |
| Numbers at rest | AES-256-GCM with a second key, the row ID as additional data | `notification` and the telco check need the number back; a value cannot be moved to another row |
| Sending | The request stores the code and answers; a job sends it through `integration` and retries while it is valid. The encrypted code is removed once sent | The answer does not wait for the provider, and a short outage does not lose the code |
| Send limit | Counted under a lock of the number | Requests at the same time cannot pass the limit |
| Device key | EC P-256; SHA256withECDSA over the bytes of a random 32-byte challenge | The algorithm that secure hardware of both platforms offers |
| Challenge | 5 minutes, one attempt, right or wrong | A signature cannot be replayed or tried again |
| Signing code | The claims are built in `adapter.out.crypto`; the JWT library signs them in `bootstrap` behind a small interface | `ARCH-COMPONENT-PLACEMENT` puts port implementations in `adapter.out`, `ARCH-SECURITY-COMPONENTS` keeps JWT libraries out of it; both rules hold unchanged |
| Step token | ES256, issuer `identity`, audience `onboarding`, `document` and `notification`, claims `app` and `sub`, 5 minutes; public keys at `GET /v1/keys` | SAD-001 Security; the services check the token without calling `identity` |
| Passkey | Verified with WebAuthn4J: origin, relying party, challenge, ES256, user presence and user verification. Attestation `none` is accepted | FR-019. No app exists, so no authenticator model can be required |
| Activation | The passkey is `INACTIVE` until the status event `COMPLETED` of `onboarding` | FR-019 and AC-013 |
| WebAuthn library | `com.webauthn4j:webauthn4j-core`, its group added to the allowed Maven groups | Spring Security's WebAuthn module does not offer the registration check as a library operation |

### Calls, commands and records

| Topic | Choice | Reason |
|---|---|---|
| Phone owner check | The identity number and name are read from `application`; `integration` asks the operator. Stored for each command and not asked twice | FR-018; a repeated command gives the same answer |
| Operator cannot answer | `UNAVAILABLE`. If `application` or the token cannot be reached, nothing is stored and `onboarding` sends the command again | A command is never dead-lettered because another service is down |
| SMS reference | `integration` takes an application ID; a code has none yet, so the verification ID is sent | The contract of PRD-002 stays as it is; see the gaps |
| Next attempt at an SMS (2027-01-01) | `integration` performs a reference once and answers a repeat with the stored outcome. When that answer says that the provider did not get the message (`UNAVAILABLE`, reason `repeated`), the next attempt uses the reference with its number, such as `<verification ID>.2`. After an unknown outcome the reference stays. Such an answer does not count against the breaker. `document` does the same for the start of a signing and `notification` for SMS and email | SAD-002: a caller that wants a new SMS uses a new attempt number. Until this date the reference never changed, so an outage of one second lost the code, against the row Sending above |
| Time limit and breaker | 5 s for a call; one breaker for each of the two services: opens at 50% failures of the last 20 calls (at least 10), for 10 s | The same as `onboarding` (DEC-025) |
| Records | Codes: 1 day. Everything of an application: 30 days after an ended draft, 1827 days after a decision or the closing of the account, not while a legal hold is confirmed. A customer without another binding is erased with it | PRD-003 FR-022, as in DEC-023 |
| Column key | A stored value starts with its key version; a new version writes new values and old ones stay readable. No job encrypts old values again | SAD-003 column encryption, as in `application` |
| Hash key | `IDENTITY_HASH_KEY` is not rotated | A number is found by its hash; a new key would make every customer new |
| Copied platform code | Listed in `sonar.cpd.exclusions` | DEC-013 K5 allows no shared library |
| Console accounts and login | Not built | No requirement of PRD-001 covers the staff accounts, and no operation for login is approved |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | They do not compose: calls behind a breaker are not retried in place. Retried work is Kafka consumption, the sending of codes on a later run and the commands `onboarding` sends again |
| PAT-021 Timeout / Retry | A call has one attempt of 5 s. A consumed event has four attempts with pauses of 1, 5 and 25 s, each bounded by the database timeouts |

```pattern-decision
{"service": "identity", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "identity", "relationship": "PAT-021"}
```

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| Device integrity and authenticator attestation | Not checked: a device key and a passkey of an emulator are accepted |
| FR-017 "a key pair held in the device's secure hardware" | The server cannot tell where the key is held without key attestation |
| Rate limits beyond FR-016 | No limit per device or address; no edge or gateway exists |
| Records of `integration` for codes | Their reference is a verification ID, which no status ever ends, so they are not erased. They hold no phone number and no message |
| FR-018 against a real operator, SMS delivery | Simulators behind `integration` |
| AC-013 "authentication with the new credential fails" | No login operation exists; what is tested is that the passkey stays inactive |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | The customer's steps have a real issuer of step tokens; limits, bindings and passkeys are enforced and tested | Attestation is missing; the local stack cannot complete a journey without reading the SMS | FR-016 to FR-019 in `identity`; gaps above |
| Require attestation now | Stronger assurance of the device | No app or device exists to produce it; nothing could be tested | FR-017 partly |
| An identity product (Keycloak passkeys and SMS) | Less own code | Binding to an application, the step token and the activation rule are not offered | SAD-001 changes |

## Anti-patterns

- Logging or returning a code, or storing it without a key.
- Activating a passkey from anything but the status of `onboarding`.
- Accepting a challenge twice.
- Reading the operator's silence as a match.

## Verification

- `./mvnw --batch-mode verify` in `services/identity` runs the unit tests of the rules and the
  integration tests of the API, security, commands, failures, records and relay.
- `python3 scripts/test-deployed.py identity --all` tests the image in a throwaway stack.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
