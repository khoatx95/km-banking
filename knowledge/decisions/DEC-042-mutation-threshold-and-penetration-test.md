# DEC-042: Mutation threshold, mutation scope and the place of the penetration test

## What

Which mutation score a service must keep, which code is mutated, and when the penetration test runs.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2027-01-01
- Decided: 2027-01-01
- Decision maker: user
- Supersedes / superseded by: none

## Why

The user asked to apply mutation and penetration testing. Parts of both existed:

- PIT mutates the `domain` package of all 15 services. It is report-only
  ([DEC-001](DEC-001-principle-verification-tooling.md)), so tests that stop asserting anything fail no check.
- ZAP and Schemathesis test each service alone. Nothing attacked the assembled system through `gateway`.

Facts on 2027-01-01:

- The tests killed 430 of 513 mutants (84%), from 53% in `bff` to 97% in `console`. New tests of the domain
  rules kill 511 (99.6%). The two left change no behavior: a boundary in `MediaType` of `document` and one in
  `SlidingWindow` of `gateway`. The lowest service is at 97.0%.
- The application layer has almost no unit tests. Its behavior is tested by the `*IT` tests, which start
  containers and take minutes per service, and PIT runs the covering tests again for each mutant.
- `scripts/test-penetration.py` starts a throwaway stack of every service, attacks it and removes it. Creating
  the topics and access rules alone takes many minutes.

## Where

`test-quality.json` and the PIT configuration of each service, `scripts/test-penetration.py`, and
`config/standards/registry.json`.

## When

From 2027-01-01, in every service. Review Q3 when a hosting environment exists.

## How

### Recommendation and questions

**Q1. Which mutation score must the domain code of each service keep?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). 90% | Each `test-quality.json` sets `mutationScore` to 0.9 and cites this record | A service with weak new tests fails CI. In the smallest, `identity` with 9 mutants, one survivor already fails: 8 of 9 is 89% |
| B. 80% | The same with 0.8 | More room, and a service can lose a fifth of its checks unnoticed |
| C. Report-only | Nothing | The score can fall back to where it was and nothing fails |

**Q2. Which code is mutated?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). `domain` only | Nothing | The rules of the business are covered in seconds. Weak tests of the use cases stay unseen |
| B. `domain` and `application` | Unit tests of the use cases with fakes of their ports, then a wider PIT scope | Finds weak tests of the use cases, at the price of a new set of unit tests in every service |

**Q3. When does the penetration test run?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). By hand before a release | `STD-TEST-07` names it as a manual review, as the load test is | No new build time, and nothing shows that it ran |
| B. Weekly and on demand in a workflow | A workflow on `main` that blocks no merge | Regressions show within a week. Whether a hosted runner has the memory for the whole stack is untested |
| C. A merge gate into `main` | Every pull request to `main` has to pass it | Nothing that weakens a defence reaches `main`, but each such pull request waits for the whole run |

### User decision

On 2027-01-01, asked whether to go with option A for DEC-043 and for all three questions of DEC-042 and then
open a pull request to `dev`, the user answered "Go ahead for all with your suggestion".

- Q1, option A: each service keeps a mutation score of at least 90%, set in its `test-quality.json`.
- Q2, option A: only the `domain` package is mutated; the PIT configuration does not change.
- Q3, option A: the penetration test is run by hand before a release; `STD-TEST-07` names it as a manual review.
- Conditions: review Q3 when a hosting environment exists. Line and branch coverage stay report-only
  ([DEC-001](DEC-001-principle-verification-tooling.md)).

## Trade-offs

A threshold keeps the tests strong and makes some changes need more tests. An automated penetration test repeats
known attacks; it does not replace a test by people who look for new ones.

## Anti-patterns

Raising the score with tests that touch a line without stating a rule. Excluding a class to reach the
threshold. Calling a passed penetration test proof that the system is secure.

## Verification

After the decision: `python3 scripts/check-test-quality.py`, `python3 scripts/test-penetration.py`,
`python3 scripts/check-standards-registry.py` and `python3 scripts/follow-ups.py`.
