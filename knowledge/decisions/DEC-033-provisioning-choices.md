# DEC-033: Implementation choices of the provisioning service

## What

Choices that building the `provisioning` service needed and that
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md),
[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) and
[SAD-002](../../docs/architecture/SAD-002-integration-adapters.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-021 (Timeout / Retry)
- Opened: 2026-12-30
- Decided: 2026-12-30
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

PRD-001 FR-035 to FR-037 say what must hold before an account is opened, that nothing is created
twice and that exhaustion is reported after 5 tries. They do not say how `provisioning` checks the
approval and the signature, what a try is, or how existing customers and closing work.

## Where

`services/provisioning/`, `deploy/local/compose.yaml`, `scripts/deliver-local.py` and the
duplication settings of SonarQube.

## When

Release 0.1.0 of `provisioning`. Revisit when the core banking system and its adapter are chosen.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its
suggestion and to record the decisions. The tables hold what Claude chose.

### Before an account is opened

| Topic | Choice | Reason |
|---|---|---|
| Approval | `provisioning` follows `risk.decision-made.v1` and `review.case-decided.v1`: the decision the command names must be the newest one and approve, or refer and be approved later by review | FR-035 without trusting the orchestrator alone; `review` has no REST read of its outcome |
| Signature | It follows `document.terms-signed.v1` and `terms-voided.v1`: the digest of the command must be the signed one and not voided | FR-035, AC-015 |
| Screening | The time in the command must be at most 24 hours old | FR-028; SAD-001 Signing and provisioning |
| An event that has not arrived yet | The try fails; the next delivery of the command checks again | Topics are not ordered among each other; no second waiting mechanism |

### Tries

| Topic | Choice | Reason |
|---|---|---|
| A try | One delivery of the command gives one try; nothing repeats a call by itself | SAD-001 One owner for retries |
| Counting | A try that does not end with an account is one of the 5, also a missing condition | FR-037: the application reaches an operator, who can retry or abandon; a stale screening is then repeated by `onboarding` |
| A new command | Starts a new count, as after an operator retry | FR-037 |
| Lookup first | Every try looks up the records of the application before it creates anything, with a new integration reference each time | FR-036, AC-022; a reused reference would only return the stored outcome |
| Unanswered creation | For 60 seconds no try and no closure runs | SAD-002 Unknown outcomes |
| Concurrent deliveries | A try holds the request for at most 3 minutes; the unique request and attempt number make a second one fail | NFR-005 |
| Existing customer | Looked up by identity number; the account is opened on the existing record | AC-018 |
| Product | One product code from configuration, `CURRENT_ACCOUNT` by default | No requirement names a product |
| Calls | 5 s for `application`, 20 s for `integration`; one breaker for each: opens at 50% failures of the last 20 calls (at least 10), for 10 s; at most 3 commands in one poll | `integration` may retry inside its own limits (PRD-002) |

### Closing and records

| Topic | Choice | Reason |
|---|---|---|
| Closing | Looks up, closes what exists and answers; with nothing to close it answers with success | SAD-001 Compensation |
| Failed closing | Not answered; `onboarding` sends the command again, without limit | SAD-001 Compensation |
| After a closing command | Nothing more is created for the application | The closure must not be undone by a late command |
| Operator read | `GET /v1/applications/{applicationId}/account-opening` with state, tries and last outcome, an addition to the REST table of SAD-001 | An operator needs the reason before retrying or abandoning (FR-037) without reading the database; codes only, so it is not audited |
| Stored data | References, codes and times; name, identity number and address are read when needed and never stored | Data minimisation |
| Records | As the other onboarding services (DEC-023): requests, tries and evidence are erased with the application | PRD-003 FR-022 |
| Copied platform code | Listed in `sonar.cpd.exclusions` | DEC-013 K5 allows no shared library |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | They do not compose: calls behind a breaker are not retried in place. The retry is the command `onboarding` sends again |
| PAT-021 Timeout / Retry | A call has one attempt with its time limit. A consumed event has four attempts with pauses of 1, 5 and 25 s for faults of the consumer itself |

```pattern-decision
{"service": "provisioning", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "provisioning", "relationship": "PAT-021"}
```

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| Core banking system | Simulated; no real adapter, so uniqueness of the reference there (NFR-005) is assumed, not tested |
| Closing an existing customer | The closure of `integration` names the customer record; whether the core banking system then keeps a record that existed before the application is its own rule |
| Account closed later, outside onboarding | No event arrives, so the record period of an open account never starts |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Follow the owners' events | The account does not depend on the word of one service | Four more consumers and a table | FR-035 |
| Trust the command | Less code | A fault in the orchestrator opens accounts | FR-035 weakly |
| Retry inside `provisioning` | Faster recovery | Two layers retry the same call | SAD-001 One owner for retries |
| Count missing conditions as tries | The application reaches an operator within about half an hour | A slow event costs a try | FR-037 |

## Anti-patterns

- Creating a record without looking up the reference first.
- Reusing an integration reference for a new attempt.
- Storing the identity number to repeat a call.
- Answering a closure that did not close.

## Verification

- `./mvnw --batch-mode verify` in `services/provisioning` runs the unit tests of the request rules
  and the integration tests of opening, closing, lost answers and the database rules.
- `python3 scripts/test-deployed.py provisioning --all` tests the image in a throwaway stack.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
