# DEC-044: Deterministic checks for the findings of the penetration test

## What

Which checks keep the findings of the penetration test from coming back, and how the services that call
`integration` test against it.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2027-01-02
- Decided: 2027-01-02
- Decision maker: user
- Supersedes / superseded by: none

## Why

The penetration test of 2027-01-01 found four defects. Each was fixed with a test, but no check required the
test to stay:

| Finding | Rule |
|---|---|
| A phone verification could start a second application ([DEC-043](DEC-043-reuse-of-a-phone-verification.md)) | `REGR-01` |
| A consent to a text that was never shown was recorded | `REGR-02` |
| The refusal of a large upload reached the app as 503 | `REGR-03` |
| An SMS, email or signing was lost after the provider was away | `REGR-04` |

The evidence gate needs only one passing test per rule, so a deleted test could go unnoticed. Three services
kept their own copy of a stand-in of `integration` with a fixed list of one-shot operations.

[DEC-008](DEC-008-security-quality-gates.md) Q8 already set the trigger of `SEC-20`: with the first security fix,
its test is tagged and the rule is added to the catalog.

## Where

`config/standards/security-gates.json`, the evidence gate, `config/spectral`, `config/conftest/policy`,
`scripts/check-standards-registry.py`, the request contracts of `application`, `bff`, `identity`, `integration`
and `onboarding`, and `tools/integration-stand-in`.

## When

From 2027-01-02, in every service. A later finding that is fixed gets a `REGR` rule in the same change.

## How

### Recommendation and questions

| Option | What changes |
|---|---|
| 1. Rule IDs | One rule for each finding, applied to the services it names, with a tagged test in each |
| 2. Static checks | `REGR-04` names every caller of a one-shot operation; an upload limit policy; `x-proof` on IDs that act as proof |
| 3. Shared stand-in | One record of `integration`, read from its contract, in the tests of its callers |
| 4. Penetration test in CI | A weekly workflow, which would replace DEC-042 Q3 |

Steps 1 and 2 were recommended first; step 4 needed a decision of its own.

### User decision

On 2027-01-02 the user answered "Go ahead for 1,2,3 with your suggestion". Step 4 was not chosen, so
[DEC-042](DEC-042-mutation-threshold-and-penetration-test.md) Q3 stays: the penetration test is run by hand.

- `SEC-20` is enforced with `REGR-01` to `REGR-04`. Findings 3 and 4 are defects of availability rather than
  vulnerabilities; they are under the same gate because the penetration test found them.
- A rule may name `services` in place of capabilities. `mustCover: one-shot-callers` requires every service
  that calls an operation marked `x-idempotency: natural-key` by `integration`.
- A service whose contract accepts bytes, or that forwards requests, sets
  `server.tomcat.max-swallow-size` to at least the largest upload of the contracts.
- A phone verification ID, challenge ID, text version or digest in a request body declares
  `x-proof: {owner, lifetime, use}`.
- The callers of one-shot operations add `tools/integration-stand-in` to their test sources with
  `build-helper-maven-plugin`. It is test code only: production code stays without a shared library
  ([DEC-013](DEC-013-factory-rules.md#rules) K5).

## Trade-offs

A deleted or failing test of a finding now blocks the merge. The checks repeat what was found; they do not find
the next missing requirement. `x-proof` is matched by property name and states an intent: no check compares the
declared lifetime with the code. The stand-in couples four test builds to the contract of `integration`.

## Anti-patterns

Tagging a test that does not make the attack of the finding. Adding a `REGR` rule with no test that fails without
the fix. Removing a service from `REGR-04` to pass the check. Treating a declared `x-proof` as proof that the
limit is enforced.

## Verification

`python3 scripts/check-standards-registry.py`, `python3 scripts/check-integration-tests.py`,
`./scripts/check-policies.sh`, `./scripts/check-api.sh` and their self-tests.
