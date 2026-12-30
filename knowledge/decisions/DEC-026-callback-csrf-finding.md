# DEC-026: SonarQube's CSRF finding on the provider callback

## What

SonarQube reports the CSRF setting of `integration` as disabled protection (rule `java:S4502`,
vulnerability), which fails the Quality Gate. Whether to accept the finding, and how.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2026-12-29
- Decided: 2026-12-30
- Decision maker: the repository owner (user)
- Supersedes / superseded by: none

## Why

A provider's callback carries no token and no cookie, only a signature over its body
(PRD-002 FR-019). It cannot take part in Spring's CSRF token exchange. The rule asks a person to
confirm that the setting is safe.

## Where

`services/integration/src/main/java/com/kbi/integration/bootstrap/SecurityConfig.java`, the
`sonarqube` workflow job and SonarQube Cloud project `khoatx95_km-banking`.

## When

Before the Quality Gate of `dev` can pass again. Review it when the callback or its authentication
changes.

## How

### Recommendation and question

The setting is safe: a state-changing request passes without the CSRF check only when it is under
`/v1/callbacks/`, carries `X-Provider-Signature` and carries no cookie. A browser cannot add that
header to a cross-site request, and the signature is verified before anything happens. Tests:
`CallbackIT`, `SecurityIT`.

Question: how should the finding be accepted?

| Option | Who does it |
|---|---|
| A (recommended). Mark the issue "Accept" in SonarQube Cloud, with a comment that names this record | The owner: the session that wrote the code has no SonarQube token |
| B. Exclude rule `java:S4502` for this one file in `sonar-project.properties` | A change in the repository, after the owner agrees |

### User decision

On 2026-12-30 the user answered "Go ahead with A for dec 026".

- Scope: the one finding of `java:S4502` on the CSRF setting of `integration`, issue
  `AaLCsf1dDQhkU8K4t5Vp` on `dev`. No other finding, rule or file.
- Condition: a change of the callback or of its authentication reopens the question.
- Not yet done: on 2026-12-30 the issue is still open in SonarQube Cloud. The session had no token,
  so the owner marks it.

### Step for the owner

1. Sign in and open the
   [issue](https://sonarcloud.io/project/issues?id=khoatx95_km-banking&branch=dev&open=AaLCsf1dDQhkU8K4t5Vp).
2. Change its status from "Open" to "Accept", with this comment:

   > Accepted under DEC-026: the CSRF check is skipped only for a request under /v1/callbacks/ that
   > carries X-Provider-Signature and no cookie. The signature over the body is verified before
   > anything happens.

## Trade-offs

| Option | Benefits | Costs and risks |
|---|---|---|
| A | The finding stays visible with who accepted it; the analysis rules do not change | A step outside the repository; a moved file or line can raise it again |
| B | Recorded in the repository | The rule is off for the whole file, also for a later unsafe change in it |

## Anti-patterns

- Hiding the setting from the scanner, for example by leaving the callback path outside Spring Security.
- Switching the rule off for the project, or setting the check to warn.

## Verification

- `./mvnw --batch-mode verify` in `services/integration`.
- SonarQube Cloud shows the issue as accepted, with the comment.
- The `sonarqube` job of the next push of `dev`: the Quality Gate passes and reports no other new
  issue.
