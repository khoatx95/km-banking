# bff

The one API for the app
([SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md),
[PRD-004](../../docs/prd/PRD-004-onboarding-channels.md) FR-004 to FR-009). The gateway serves its
paths under `/api`. It decides nothing about an application: it sends each step once to the service
that owns it, with the caller's own proof, and that service checks it. It stores nothing.

- Base package: `com.kbi.bff`
- Java 21, Spring Boot; no database, no broker
- Runbook: [RUNBOOK.md](RUNBOOK.md); contract: [api/openapi.yaml](api/openapi.yaml)

## What it relays

| Operation | Owner | Sent with |
| --- | --- | --- |
| Send and confirm a one-time password; start an application | `onboarding` | bff's own token |
| Device challenge; step token | `identity` | bff's own token |
| Status, consent, customer data, passkey, submission, acceptance of the terms, cancellation | `onboarding` | The step token |
| Upload of a file | `document` | The step token |
| Push target, push receipt | `notification` | The step token |
| Current terms | `onboarding` and `document` | The step token |
| Consent texts, including that of a recovery | bff | Public |
| Code for a recovery or suspension, suspension, start of a recovery, its device challenge and recovery token | `identity` | bff's own token |
| Status, passkey, consent, submission and cancellation of a recovery | `identity` | The recovery token |
| Upload of a capture of a recovery | `document` | The recovery token |
| Push target of the new device | `notification` | The recovery token |
| Confirmation and objection with an earlier device; challenge and check of an authentication | `identity` | bff's own token |

The paths are those of the owner, so a step is easy to follow through the logs.

- A step that needs a step token or a recovery token answers 401 without one. A step that bff sends
  with its own token takes none from the app and answers 400, so bff never uses its own token for a
  request that came with one.
- A refusal keeps the status of the owner and one listed reason code; an unknown code becomes
  `REFUSED`, and the owner's text never reaches the app. A failure of an owner answers 503 with
  `Retry-After`.
- The terms are returned only when the SHA-256 of the text is the digest that `onboarding` sends
  for signing; otherwise 503 and the metric `kbi.bff.terms.mismatches`.
- An uploaded file is passed on while it arrives, with its length, and is written nowhere.
- The `Idempotency-Key` of the app is passed as received; bff repeats nothing.

A consent is passed on only when it names the current text of its purpose; another version answers 422.
The text of a recovery consent is read from `/v1/recovery-consent-text`.
The consent texts are files with version, approver and approval time under
[resources/consent](src/main/resources/consent/consent.yaml); the service does not start when a
purpose has no approved text. The texts of the local stack are placeholders.

## Settings

| Setting | Environment variable | Meaning |
| --- | --- | --- |
| `bff.features.journey-enabled` | `BFF_JOURNEY_ENABLED` | Off: every operation answers 503, except suspending and objecting (below) |
| `bff.services.*` | `BFF_ONBOARDING_URL`, ..., `BFF_CLIENT_SECRET` | Owners, token endpoint and client |

Blocking a stolen device or a false recovery has no switch
([SAD-005](../../docs/architecture/SAD-005-credential-recovery.md) Deployment): the code for it, its
confirmation, the suspension, and the challenge and objection of an earlier device are served with
the journey switched off too.

Time limits: 2 seconds to connect, 20 seconds for a step, 60 for a file; one circuit breaker for
each owner.

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests, coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
```

The tests need no Docker: listeners with their own certificates stand in for the four owners and the
token endpoint. The whole journey is run by the [test client](../../tools/test-client/README.md)
against the local stack.
