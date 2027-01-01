# DEC-032: Implementation choices of the review service

## What

Choices that building the `review` service needed and that
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) and
[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-021 (Timeout / Retry)
- Opened: 2026-12-30
- Decided: 2026-12-30
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

PRD-001 FR-032 to FR-034 and NFR-009 say that cases are queued by age and risk, held by one reviewer,
decided by two people, masked until opened and audited. They do not say what a reviewer may propose,
whether every outcome needs two people, what working time is, or how a value is opened.

## Where

`services/review/`, `deploy/local/compose.yaml`, `scripts/deliver-local.py` and the duplication
settings of SonarQube.

## When

Release 0.1.0 of `review`. Revisit when the bank gives its holiday calendar and review procedure, and
when a review console exists.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its
suggestion and to record the decisions. The tables hold what Claude chose.

### Cases and the two people

| Topic | Choice | Reason |
|---|---|---|
| Two people | Every outcome, also a rejection and a request for more information | FR-033 names the outcome, without exception |
| Holding | One reviewer at a time, by a unique open assignment. A proposal gives the case back to the queue; the second person takes it, then confirms or does not agree | SAD-001 Consistency; AC-021 |
| The proposer | Can neither take the case again nor confirm: HTTP 403; also a check constraint on the two people | FR-033 |
| Disagreement | The case opens again without a proposal; the proposal and the answer are kept | Who was asked and what they said stays visible |
| Reasons | A closed list of codes, each of one outcome; no free text | A comment field would collect personal data and could not be masked |
| Order | Cases with a screening match first, then the oldest | FR-032: by age and risk |
| Closing | An application that becomes `CANCELLED`, `EXPIRED`, `REJECTED`, `FAILED` or `COMPLETED` closes its waiting case | Nobody should review what ended |
| Working time | Monday to Friday, 08:00 to 17:00 in Vietnam, without holidays. A case is late after 4 working hours and counted as in time when decided within 8 | NFR-009 |
| Late cases | A gauge every minute and the Prometheus alert `ReviewCaseLate`, written by the service beside its SLO rules | NFR-009 asks for an alert for one case, which a burn-rate objective would raise late |

### What a reviewer sees

| Topic | Choice | Reason |
|---|---|---|
| Masking | The case shows codes, scores, matches and the names of the files. The identity number is masked; images and the number are opened by requests of their own | FR-034 |
| Who may open | The reviewer who holds the case | Least access; the audit entry then has a case |
| Audit | Committed before the content is read, so no content leaves without an entry; an attempt that fails afterwards is also on record | FR-034, SAD-001 |
| Identity number | Read from the chip file through a read grant of `document` | `review` is not a caller of `application` (SAD-001 REST) |
| Files | Every opening takes a new grant and streams the bytes; nothing is stored or cached | FR-021 |

### Commands, calls and records

| Topic | Choice | Reason |
|---|---|---|
| Command | The risk decision of the command gives priority and reasons; without one the case has normal priority | SAD-001 REST |
| `risk` cannot answer | No case is opened; `onboarding` sends the command again | SAD-001 One owner for retries |
| Repeated command | A decided case publishes its result again; a waiting case stays | One case for one command |
| Calls | 5 s each; one breaker for each service: opens at 50% failures of the last 20 calls (at least 10), for 10 s; at most 10 commands in one poll | As in `risk` (DEC-031) |
| Records | As the other onboarding services (DEC-023): cases, assignments and proposals are erased with the application | PRD-003 FR-022 |
| Copied platform code | Listed in `sonar.cpd.exclusions` | DEC-013 K5 allows no shared library |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | They do not compose: calls behind a breaker are not retried in place. Retried work is Kafka consumption and the commands `onboarding` sends again |
| PAT-021 Timeout / Retry | A call has one attempt with its time limit. A consumed event has four attempts with pauses of 1, 5 and 25 s, each bounded by the database timeouts |

```pattern-decision
{"service": "review", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "review", "relationship": "PAT-021"}
```

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| Second factor at staff sign-in (SAD-001 Security) | A setting of the identity provider; the local realm does not require it |
| Review console | Not built; the API is what a console would call |
| Holidays of the bank | Not known, so a case opened before a holiday is late too early |
| NFR-009, 95% within 8 working hours | Measured by the counter `kbi.review.cases.decided`; no report or objective is defined on it |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Two people for every outcome | One rule; no rejection by one person alone | Twice the work for clear rejections | FR-033 |
| Two people for approvals only | Faster rejections | Reads FR-033 narrowly; one person could refuse an applicant | FR-033 at risk |
| Reason codes only | No personal data in free text; results are countable | A reviewer cannot explain an unusual case | FR-030, FR-034 |
| Opening as a request of its own | Each opening has one audit entry | More requests from the console | FR-034 |

## Anti-patterns

- Returning a value or an image together with the case.
- Returning content before its audit entry is committed.
- Letting the proposer confirm by taking the case again.
- Logging what was opened.

## Verification

- `./mvnw --batch-mode verify` in `services/review` runs the unit tests of the case rules and the
  working time, and the integration tests of the flow, the openings and the database rules.
- `python3 scripts/test-deployed.py review --all` tests the image in a throwaway stack.
- `python3 scripts/check-slo.py` tests the alert `ReviewCaseLate`.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
