# DEC-041: Evidence for the console's sign-in and for the load test

## What

Two checks are recorded as waiting for something that now exists. `console` is an OpenID Connect client, and
`STD-SEC-04` says no service is one. A load test exists, and `STD-TEST-06` says no load environment does. How
each is verified.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2027-01-01
- Decided: 2027-01-01
- Decision maker: the repository owner (user)
- Supersedes / superseded by: none

## Why

A registry that says "not yet" for something that exists hides that nothing requires the evidence.
`SignInIT` of `console` tests state, nonce, PKCE and the issuer, audience and signature of the ID token, but no
rule requires the state and nonce tests, so removing them would pass every check. `scripts/test-load.py` is run
by hand and by no workflow.

## Where

`config/standards/registry.json`, the integration evidence gate and its catalogs, `services/console`,
`scripts/test-load.py` and `.github/workflows`.

## When

Before either check is recorded as met. Review Q1 when a second OpenID Connect client appears, and Q2 when a
hosting environment exists.

## How

### Recommendation and questions

**Q1. How is the sign-in of an OpenID Connect client verified?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). Rules in the evidence gate | A capability for OpenID Connect clients, detected from their configuration, with rules for state, nonce, ID token validation and PKCE; the tests of `console` are tagged, and one for an expired ID token is added | Every later client needs the same tests. The tests are the project's own, not a certification. Discovery does not apply: `console` has fixed addresses |
| B. A plus the OpenID Foundation conformance suite | Also a run of the suite against `console` | Independent evidence, at the price of another server to run and keep; its fit for this stack is untested |
| C. Manual review | `STD-SEC-04` becomes `manual` | No new work, and removing a test goes unnoticed |

**Q2. What is the load test's place?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). A scheduled and on-demand workflow | Runs weekly and by hand on `main`, fails on a missed target, blocks no merge; `STD-TEST-06` becomes `report-only` | Regressions show within a week. Only one full run has met every target, so how often it passes on a hosted runner is unknown |
| B. A merge gate into `main` | Runs on every pull request to `main` and must pass | Nothing slower reaches `main`, but each such pull request waits for more than an hour of load, and a flaky run blocks it |
| C. By hand | `STD-TEST-06` becomes `manual`: run before a release | No new work, and nothing shows that it ran |

### User decision

On 2027-01-01, asked both questions with the options above, the user answered "Required tests (Recommended)" for
Q1 and "By hand only" for Q2.

- Q1, option A: rules in the evidence gate for every OpenID Connect client. The conformance suite is not adopted.
- Q2, option C: the load test is run by hand before a release. `STD-TEST-06` becomes `manual`. No workflow runs
  it.

## Trade-offs

Rules and workflows add build time and upkeep. Manual review costs nothing now and gives no repeatable
evidence.

## Anti-patterns

Marking a check enforced when its tests can be removed unnoticed. Calling one load run proof that the targets
are always met.

## Verification

After the decision: `python3 scripts/check-standards-registry.py`, the affected self-tests,
`python3 scripts/follow-ups.py`, the tests of `console`, and for Q2 A or B one run of the workflow.
