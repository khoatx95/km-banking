# DEC-031: Implementation choices of the risk service

## What

Choices that building the `risk` service needed and that
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) and
[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-021 (Timeout / Retry)
- Opened: 2026-12-30
- Decided: 2026-12-30
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

PRD-001 FR-029 to FR-031 and FR-040 say that rules and a score decide `APPROVE`, `REVIEW` or
`REJECT`, that a missing input never approves, and that children and foreigners are refused. They do
not say which values are weak, how they are counted, or from which score a person decides.

## Where

`services/risk/`, `deploy/local/compose.yaml`, `scripts/deliver-local.py` and the duplication
settings of SonarQube.

## When

Release 0.1.0 of `risk`. Revisit the values when the bank approves rules and real providers give
real scores.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its
suggestion and to record the decisions. The tables hold what Claude chose.

### Rules

| Topic | Choice | Reason |
|---|---|---|
| Rejection | The hard rules `under-age` and `not-citizen`, read from the eKYC check; a rejection names only them. The shipped file rejects nothing by score | FR-040; no bank limit for a score exists |
| Review | A missing eKYC or screening result, an eKYC check that did not pass, a screening match, a SIM owner that differs or could not be checked, or a score from the review limit | FR-031, AC-018 |
| Approval | Only when none of the above applies | FR-029, FR-031 |
| Score | 20 points for each of: face likeness below 0.9, presentation attack from 0.15, text confidence below 0.9. A person decides from 40 | Two weak signals together are worth a look although each passed `ekyc` |
| Reasons | Codes only, at most 16 | FR-030; the contract of `onboarding` |
| Check of another application | Treated as missing | A command must not borrow another applicant's result |

### Inputs, commands and records

| Topic | Choice | Reason |
|---|---|---|
| Inputs | The checks named by the command are read from `ekyc` and `screening`; the number owner result from `identity` | SAD-001 REST |
| A service that cannot answer | No decision is stored or published; `onboarding` sends the command again. A check that does not exist is an answer: missing | SAD-001 One owner for retries |
| Repeated command | The stored decision is published again | FR-029: the same application is decided once for a command |
| Replay | Each decision keeps the values it was decided from, and each rule file its comfort levels, points and limits, so an outcome can be computed again from the database | AC-020 |
| Rule file | Version, approver, approval time and values, registered with its SHA-256 at start. The hard rules and the missing-input rules are code | FR-041: a change of a value needs no code; a change of a hard rule is a release |
| Shipped approval | The approver of the shipped file is this record: local stack and test data only | The bank has approved no rule |
| Decision details | `review` only: codes, scores and flags, never a name or a number | SAD-001 REST, FR-030 |
| Calls | 5 s for each of the three services; one breaker each: opens at 50% failures of the last 20 calls (at least 10), for 10 s; at most 10 commands in one poll | As in `identity` (DEC-027) |
| Records | As the other onboarding services (DEC-023). The rule files are not erased with applications | PRD-003 FR-022 |
| Copied platform code | Listed in `sonar.cpd.exclusions` | DEC-013 K5 allows no shared library |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | They do not compose: calls behind a breaker are not retried in place. Retried work is Kafka consumption and the commands `onboarding` sends again |
| PAT-021 Timeout / Retry | A call has one attempt with its time limit. A consumed event has four attempts with pauses of 1, 5 and 25 s, each bounded by the database timeouts |

```pattern-decision
{"service": "risk", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "risk", "relationship": "PAT-021"}
```

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| FR-029 rules of the bank | The values are placeholders for the local stack |
| FR-029 rule changes by approval of two people | A rule file is approved by its recorded approver and delivered as a release; there is no screen or API to propose and approve one |
| Device and velocity signals | Not in PRD-001; not read |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Hard rules in code, values in an approved file | A replay needs only the stored rows; the refusals of FR-040 cannot be configured away | A new kind of rule needs a release | FR-029 to FR-031, FR-040, AC-020 |
| A rule engine | Rules change without a release | A further tool to run, secure and test for a handful of rules | Not required |
| A statistical score | Finer ranking | No data to fit it on, and reasons that are harder to state | FR-030 at risk |

## Anti-patterns

- Approving when a service gave no answer.
- Letting a score override a hard rule.
- Changing a rule file without a new version.
- Keeping names or identity numbers with a decision.

## Verification

- `./mvnw --batch-mode verify` in `services/risk` runs the unit tests of the rules and the
  integration tests, among them the replay of 1,000 stored decisions (AC-020).
- `python3 scripts/test-deployed.py risk --all` tests the image in a throwaway stack.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
