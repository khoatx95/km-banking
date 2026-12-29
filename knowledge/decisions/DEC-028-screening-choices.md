# DEC-028: Implementation choices of the screening service

## What

Choices that building the `screening` service needed and that
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) and
[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-021 (Timeout / Retry)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

PRD-001 FR-026 to FR-028 and FR-041 say what is checked and that thresholds are approved. They do not
say what counts as a match, what the blocklist holds, how it is changed, or what happens when a search
cannot be done.

## Where

`services/screening/`, the watchlist result of `services/integration/`, `deploy/local/compose.yaml`,
`scripts/deliver-local.py` and the duplication settings of SonarQube.

## When

Release 0.1.0 of `screening`. Revisit the blocklist and the thresholds when the bank's compliance team
gives its own rules, and the providers when real ones exist.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its suggestion
and to record the decisions. The tables hold what Claude chose.

### Checks and results

| Topic | Choice | Reason |
|---|---|---|
| Watchlist match | A match counts when its score is at least the minimum of the approved policy; a match without a score counts in full | FR-041. A provider that gives no score must not hide a match |
| Date of the watchlist data | `integration` returns `dataAsOf` with every watchlist result, and it is stored with the check | FR-026: a clear result otherwise names no list version |
| Blocklist match | Exact identity number, compared as a keyed hash | SAD-001 Versioned policies. A name match needs rules that nobody has given |
| Existing customer | A customer search of the core bank by identity number | FR-027 |
| Open application | Another application with the same number that has not reached a final status. Screenings of one number wait on a lock of its hash | FR-027: two applications screened at once must see each other |
| Outcome | `HIT` with one reason code for each kind of match, else `CLEAR`. The service decides nothing about the customer | PRD-001 components: `screening` does not reject |
| A search that cannot be done | Nothing is stored or published; `onboarding` sends the command again. A repeated command of a finished check publishes the stored result | SAD-001 One owner for retries. A result `UNAVAILABLE` would count as screened |
| Nationality | Taken from the application data as ISO alpha-2; Vietnam when none is given | The watchlist contract requires one |

### Blocklist and policy

| Topic | Choice | Reason |
|---|---|---|
| Change of the blocklist | The whole list, by `PUT` with an ID of the caller, approved by another person with the role `compliance`; an older proposal cannot replace a newer list | SAD-001 asks for import and approval by two people. A repeated request makes no second version |
| Size | At most 50,000 numbers in one request | Bounded input; a larger list needs another way to load it |
| Policy file | Version, approver, approval time and minimum score 0.7, registered with its SHA-256 at start; changed content under one version stops the start | FR-041, SAD-001 |
| Shipped approval | The approver of the shipped file is this record: it is for the local stack and test data only | The bank has approved no threshold |

### Calls and records

| Topic | Choice | Reason |
|---|---|---|
| Time limits | 5 s for `application`, 12 s for `integration` | `integration` may take 10 s with its own retries (PRD-002) |
| Kafka batch | At most 8 records in one poll | 8 records at the limits above end within the 5 minute poll interval |
| Breaker | One for each of the two services: opens at 50% failures of the last 20 calls (at least 10), for 10 s | As in `identity` (DEC-027) |
| Check details | `risk` and `review` only; lists, scores and topics, never a name | SAD-001 REST, FR-030 |
| Records | As the other onboarding services: 30 days after an ended draft, 1827 days after a decision or the closing of the account, not while a legal hold is confirmed. The blocklist and the policies are not erased with applications | PRD-003 FR-022, DEC-023 |
| Hash key | `SCREENING_HASH_KEY` is not rotated in place | A number is found by its hash |
| Copied platform code | Listed in `sonar.cpd.exclusions` | DEC-013 K5 allows no shared library |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | They do not compose: calls behind a breaker are not retried in place. Retried work is Kafka consumption and the commands `onboarding` sends again |
| PAT-021 Timeout / Retry | A call has one attempt with its time limit. A consumed event has four attempts with pauses of 1, 5 and 25 s, each bounded by the database timeouts |

```pattern-decision
{"service": "screening", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "screening", "relationship": "PAT-021"}
```

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| FR-026 against real list data, FR-027 against a real core bank | Simulators behind `integration` |
| Blocklist by name or other attributes | Only identity numbers |
| Removal and history of blocklist entries | A change replaces the list; old versions stay as hashes without an expiry |
| Threshold approval by the bank | Missing |
| Searches in parallel (SAD-001 risks, 60 seconds to a decision) | The watchlist and core bank searches run one after the other |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | Every screening names what was searched; the blocklist holds no readable data | No name matching on the blocklist; a slow provider delays the application | FR-026 to FR-028 and FR-041; gaps above |
| Publish `UNAVAILABLE` | `onboarding` learns at once | It would be taken as a finished screening | FR-028 at risk |
| Store the blocklist as readable entries | Name matching and a readable list | A database of listed people, against SAD-001 | SAD-001 unmet |

## Anti-patterns

- Reporting `CLEAR` when a search gave no answer.
- Keeping names or identity numbers in the check, the event or a log.
- One person changing the list in force.
- Changing a policy file without a new version.

## Verification

- `./mvnw --batch-mode verify` in `services/screening` runs the unit tests of the rules and the
  integration tests of results, the blocklist, security, commands, failures, records and relay.
- `python3 scripts/test-deployed.py screening --all` tests the image in a throwaway stack.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
