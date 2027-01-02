# DEC-030: Implementation choices of the eKYC service

## What

Choices that building the `ekyc` service needed and that
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) and
[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-021 (Timeout / Retry)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none. The `CHIP` file and the FR-023 gap are superseded by
  [DEC-047](DEC-047-credential-recovery-implementation.md)

## Why

PRD-001 FR-023 to FR-025 and FR-040 say what is checked and reported. They do not say what counts as
a capture, what the app uploads for the chip, which scores pass, or what happens when a check cannot
be done.

## Where

`services/ekyc/`, `deploy/local/compose.yaml`, `scripts/deliver-local.py` and the duplication
settings of SonarQube.

## When

Release 0.1.0 of `ekyc`. Revisit the thresholds and the `CHIP` format when the bank approves
thresholds, a real vendor exists and the mobile app is built.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its suggestion
and to record the decisions. The tables hold what Claude chose.

### Checks and results

| Topic | Choice | Reason |
|---|---|---|
| Verdict of one capture | Not passed when the chip is not authentic, the card expired, the national identity record is missing or differs, the printed number or name differs from the chip, or a score is past its rejection threshold. Uncertain when the national identity system was not asked, or a score or the text reading is between the thresholds. Else passed | FR-023, FR-024 |
| Outcome | Passed: `PASSED`. The third counted capture that did not pass: `FAILED`, also when it was only uncertain, and no capture passes after three. Else `INCONCLUSIVE` for uncertain and `RECAPTURE` for not passed | FR-025, AC-016 |
| What counts as a capture | Every capture without a pass, also an unreadable one. A missing file is `RECAPTURE` with `capture-missing` and is not counted | A file that never arrived is not an attempt of the applicant; an unreadable one is |
| Names | Compared after Unicode NFC, with single spaces, in upper case. Diacritics count | The chip and the national record hold the name with diacritics |
| Age and citizenship | Taken from the chip on the day of submission, which is the time of the command in Vietnam. Born on 29 February turns 18 on 28 February of a common year. Citizen means nationality `VNM` | FR-040, AC-026. `risk` rejects; `ekyc` only reports |
| National identity record | Asked only with the consent `NATIONAL_ID_DATA`; without it the result is at best `INCONCLUSIVE` with `national-id-not-consented` | PRD-002: the adapter needs a consent ID |
| Chip data | Written to `application` as source `CHIP` before the result is published, unless the capture did not pass | `screening` and `provisioning` read it from `application` |
| A check that cannot be done | Nothing is stored or published; `onboarding` sends the command again. A repeated command of a finished check publishes the stored result | SAD-001 One owner for retries |

### Contract with the app and with document

| Topic | Choice | Reason |
|---|---|---|
| Captures | The newest file of each of the kinds `ID_FRONT`, `ID_BACK`, `SELFIE`, `PORTRAIT` and `CHIP` | The applicant captures again by uploading new files |
| `CHIP` file | JSON with `documentNumber`, `identityNumber`, `fullName`, `dateOfBirth`, `sex`, `nationality`, `permanentAddress`, `dateOfExpiry` and `securityObject` | Nothing defines it; the app reads the chip, the server checks the security object |
| Images for the vendor | `ekyc` asks `document` for one grant for each vendor operation and image, with reader `integration` and purpose `ekyc-check` | SAD-001: images go to the vendor through `integration`, not through `ekyc` |

### Calls, policy and records

| Topic | Choice | Reason |
|---|---|---|
| Time limits | 5 s for `application` and `document`, 14 s for the national identity system, 24 s for the vendor operations | `integration` may retry inside its own limits (PRD-002) |
| Kafka batch | At most 2 records in one poll | A check makes several slow calls in sequence |
| Breaker | One for each service called: opens at 50% failures of the last 20 calls (at least 10), for 10 s | As in `identity` (DEC-027) |
| Policy file | Version, approver, approval time and thresholds: face match passes from 0.8 and fails below 0.65; presentation attack is uncertain from 0.3 and rejected from 0.7; text reading is uncertain below 0.8. Registered with its SHA-256 at start | FR-041, SAD-001 |
| Shipped approval | The approver of the shipped file is this record: it is for the local stack and test data only | The bank has approved no threshold |
| Check details | `risk` and `review` only: scores, thresholds, model versions, adult and citizen; never a name, a number or an image | SAD-001 REST, FR-030 |
| Records | As the other onboarding services (DEC-023). The policies are not erased with applications | PRD-003 FR-022 |
| Copied platform code | Listed in `sonar.cpd.exclusions` | DEC-013 K5 allows no shared library |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | They do not compose: calls behind a breaker are not retried in place. Retried work is Kafka consumption and the commands `onboarding` sends again |
| PAT-021 Timeout / Retry | A call has one attempt with its time limit. A consumed event has four attempts with pauses of 1, 5 and 25 s, each bounded by the database timeouts |

```pattern-decision
{"service": "ekyc", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "ekyc", "relationship": "PAT-021"}
```

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| FR-023 chip data unchanged | Only the security object is verified by `integration`. The hashes of the data groups are not compared with it, so a changed data group under a genuine security object is not seen. The contract of `integration` has no operation that takes the data groups |
| FR-024 liveness against a real vendor | Simulators behind `integration` |
| AC-016 with a real card and a real video | Tested with the answers of a stub only |
| Text of the card in `application` | The text read is compared and discarded |
| Threshold approval by the bank | Missing |
| A decision within 60 seconds (SAD-001 risks) | The vendor operations run one after the other |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | Every result names its thresholds and models; no data or image is kept in `ekyc` | The chip check is weaker than passive authentication; slow vendors delay the application | FR-024, FR-025, FR-040, FR-041; gaps above |
| Publish a result when a provider is down | `onboarding` learns at once | The applicant would lose an attempt or wait for a review that decides nothing | FR-025 at risk |
| Count a missing file as a capture | Simpler rule | An upload that failed would use up the limit | AC-016 met, applicants harmed |

## Anti-patterns

- Reporting `PASSED` when a provider gave no answer.
- Keeping images, names or identity numbers in the check, the event or a log.
- Letting a fourth capture pass.
- Changing a policy file without a new version.

## Verification

- `./mvnw --batch-mode verify` in `services/ekyc` runs the unit tests of the rules and the
  integration tests of results, the capture limit, security, commands, failures, records and relay.
- `python3 scripts/test-deployed.py ekyc --all` tests the image in a throwaway stack.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
