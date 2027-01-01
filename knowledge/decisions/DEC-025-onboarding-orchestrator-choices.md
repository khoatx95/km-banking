# DEC-025: Implementation choices of the onboarding orchestrator

## What

Choices that building the `onboarding` service needed and that
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) and
[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-021 (Timeout / Retry)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

SAD-001 gives the statuses, transitions, commands, timers and tokens. It does not fix the API of
services that are not built, how a customer's repeated start is answered, how long a step token
lives, how the orchestrator calls other services, or what runs while most steps have no service.

## Where

`services/onboarding/`, the identity stand-in in `deploy/local/simulator/`, and the Keycloak clients
of `scripts/platform_local.py`.

## When

Release 0.1.0 of `onboarding`. Revisit each consumer-defined contract when its producer is built, and
the feature flag when a journey can run end to end.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its suggestion
and to record the decisions. The tables hold what Claude chose.

### Order and scope

| Topic | Choice | Reason |
|---|---|---|
| Order | `onboarding` is built after `application` and `integration`, before the other services | SAD-001 lists it first with simulated capability services; the other services answer its commands |
| New applications | Off by default (`ONBOARDING_NEW_APPLICATIONS`) | Eight services of the journey do not exist; a started application could not finish |
| Missing services | Result events are read by the contract in this service's AsyncAPI document, and integration tests publish them; there is no simulated service in the deployed stack except the identity calls | A producer takes over its contract when it is built |
| `identity` stand-in | The provider simulator answers code, verification and device binding calls; it issues no step token | Enough to start an application locally. The standard library cannot sign ES256, and a committed signing key would be a committed secret |

### API and callers

| Topic | Choice | Reason |
|---|---|---|
| Before a step token exists | The BFF calls phone verification and start with its Keycloak service token (client `bff`); `onboarding` passes them to `identity` | SAD-001 gives the BFF these calls; a customer has no token yet |
| `identity` contract | `POST /v1/phone-verifications`, `POST .../{id}/attempts`, `GET .../{id}`, `PUT /v1/applications/{id}/device-binding`, `POST .../passkey-options`, `POST .../passkeys` | Fixed by the consumer until `identity` is built |
| Step token | ES256, issuer `identity`, audience `onboarding`, claim `app` with the application ID, at most 5 minutes; another application answers 404 | SAD-001 Security and PRD-001 FR-012 |
| One open application | One for each subject. The same device gets it back; another device must ask to replace it, which cancels the old one | PRD-001 FR-001 and SAD-001 Another device |
| Refusal before effects | A start that will be refused calls nothing in `identity` | No binding is left for an application that does not exist |
| Operators | Retry, abandonment and dead-letter replay need the realm role `operator` | PRD-001 FR-010 |
| Reason codes | A small neutral set; a problem has the property `reason` | PRD-001 FR-008: no match, signal or score is revealed |

### Workflow and messages

| Topic | Choice | Reason |
|---|---|---|
| Commands | Identifiers and a command ID only; no customer data | PRD-001 NFR-008 |
| Resends | From 60 s, doubling to 1 hour, with up to 20% jitter. The review command is not sent again | PRD-001 FR-006; a second review case would be a second piece of work for a person |
| Timers | A job every 10 s claims due timers with `FOR UPDATE SKIP LOCKED` | PRD-001 NFR-006 allows 60 s; two instances apply a timer once |
| Status events | None for the creation of a draft; one for each later change | No consumer acts on a new draft |
| Terms | Version and SHA-256 digest from configuration; a signature of other terms is recorded and ignored | `document` does not exist |
| Records | As in `application` (DEC-023): 30 days after an ended draft, 1827 days after a decision or the closing of the account, not while a legal hold is confirmed | PRD-003 FR-022 |

### Calls to other services

| Topic | Choice | Reason |
|---|---|---|
| Token | Client credentials with the optional scope `aud-<service>`: one token for one audience | A token for one service cannot be replayed at another |
| Keycloak clients | Delivery and the test stack create or update them; they are not part of the imported realm | A realm is imported once; an existing stack would not get the client |
| Time limit and retries | 5 s for a call; no retry while the customer waits | The caller repeats with the same `Idempotency-Key`; SAD-001 gives one owner for retries |
| Circuit breaker | One for each service: opens at 50% failures of the last 20 calls (at least 10), for 10 s | Stops a failing service from holding request threads |
| Bulkhead and fallback | None | A step that needs an unreachable service has no other answer |
| Copied platform code | Listed in `sonar.cpd.exclusions` of SonarQube | DEC-013 K5 allows no shared library, so each service carries the same record and message code |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | They do not compose: calls behind a breaker are not retried, and the retried work is Kafka consumption and command resends, which no breaker guards |
| PAT-021 Timeout / Retry | A call has one attempt of 5 s. A consumed event has four attempts with pauses of 1, 5 and 25 s, each bounded by the database timeouts |

```pattern-decision
{"service": "onboarding", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "onboarding", "relationship": "PAT-021"}
```

### Test evidence

`services/onboarding/integration-tests.json` marks the conditional rules that do not apply, each with
its reason.

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| PRD-001 journey (AC-001 to AC-009 across services) | `identity`, `document`, `ekyc`, `screening`, `risk`, `review`, `provisioning` and `notification` are not built. No application can finish outside the integration tests |
| FR-006 and AC-005 "notify the customer" | `notification` does not exist |
| AC-002, AC-009 | Only the contracts and ownership checks of built services can be shown |
| AC-007 | Compensation is tested against published results, not against the services that would do it |
| NFR-001 to NFR-004, NFR-009 | No load test and no review queue |
| AC-008 | One workflow version exists; an upgrade with an application in flight is not tested |
| Local stack | No customer step can be made: nothing issues a step token |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | The workflow rules, their durability and their contracts are built and tested before the other services | Contracts defined by the consumer may change when producers are built; no journey runs | FR-001 to FR-012 in `onboarding`; gaps above |
| Build the capability services first | Contracts defined by producers | Nothing exercises their commands, and no status exists to report | Same |
| Simulate every missing service in the stack | A journey runs locally | A second implementation of eight services to keep in step | Journey demonstrable, not met |

## Anti-patterns

- Setting the status of an application from anywhere but the state machine.
- Putting customer data, a phone number or a score into a command, a status event or a log.
- Retrying a call while the customer waits, or without an idempotency key.
- Committing a signing key so that the local stack can issue step tokens.

## Verification

- `./mvnw --batch-mode verify` in `services/onboarding` runs the unit tests of the workflow rules and
  the integration tests of the API, security, messages, timers, failures and relay.
- `python3 scripts/test-deployed.py onboarding --all` tests the image in a throwaway stack.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
