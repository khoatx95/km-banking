# DEC-024: Implementation choices of the integration service

## What

Choices that building the `integration` service and its provider simulator needed and that
[PRD-002](../../docs/prd/PRD-002-integration-adapters.md) and
[SAD-002](../../docs/architecture/SAD-002-integration-adapters.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-018 (Retry / Rate Limiter),
  PAT-019 (Retry / Bulkhead), PAT-021 (Timeout / Retry)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

SAD-002 gives the adapters, operations, limits and order of the resilience mechanisms. It does not
fix how the limits are enforced, how a repeated request is answered, what a callback signature covers,
how the audit entry holds the fields of FR-011, or which providers the first release talks to.

## Where

`services/integration/` and `deploy/local/simulator/`.

## When

Release 0.1.0 of `integration`. Revisit the providers when a real one is to be connected, and the
document contract when `document` is built.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its suggestion and
to record the decisions. The tables hold what Claude chose.

### Order and scope

| Topic | Choice | Reason |
|---|---|---|
| Order | `integration` is built before `identity` and the other onboarding services | It is all of PRD-002, and four of them call it. The order is a delivery sequence, not an architecture choice |
| Providers | Every adapter has a client of the provider simulator; `email` also has an SMTP client. No client of VNPT eKYC, OpenSanctions yente, a CAMARA telco, Apache Fineract, EU DSS or FCM is built | Each needs its own contract work against the real product. The client interface and the lane stay when one is added |
| Simulator | One Python program in an image of its own, for the local stack and the integration tests; faults and received requests under `/_control`, without authentication | PRD-002 FR-023. It is reachable only inside the stack's network and holds synthetic data only |

### Calls

| Topic | Choice | Reason |
|---|---|---|
| Callers and limits | Fixed in the code, in one list of operations; limits and concurrency can be changed by configuration, callers cannot | PRD-002 gives both; who may call is a security rule, not a setting |
| Lanes | One per operation: its own concurrency limit and breaker; the request rate is shared by the operations of an adapter; a connection pool per adapter | A provider's rate belongs to the provider; a failing operation does not stop another |
| Time limits | Virtual threads; an attempt or the whole call that runs too long is interrupted | The limit holds even when the client does not time out |
| Retries | Exponential backoff from 200 ms, factor 2, 50% jitter; `Retry-After` is respected when it fits the total limit | PRD-002 FR-004 |
| Breaker trials | One failed trial call opens the breaker again | FR-006 asks for 5 successful trial calls to close it |
| Refused credential | On HTTP 401 the same request is sent once with the next credential | The refused request had no effect, so this is safe for every operation |
| Signing | Not safe to repeat | The providers of this release give no idempotency key |
| Key of a repeat | Operation, calling service and reference, for creations and closures too. The caller builds that reference from the application ID and the operation | SAD-002 names both the reference and "application ID and operation"; a new attempt must be able to use a new reference |
| Connections | One HTTP client for each adapter; the lanes bound how many connections it opens | The Java client has no setting for the size of its pool |
| Read grants | One path segment of letters, digits and `._~-` that does not start with a dot | A grant must not reach another path of `document` |
| Repeated reference | An operation that cannot be repeated is stored before the call; the same reference from the same caller returns the stored outcome without its result data, and another application gets 409. A repeatable operation is performed again | PRD-002 FR-005; no result data is stored (FR-010) |
| Left running | An operation without an outcome after 60 s becomes `OUTCOME_UNKNOWN`, checked every 30 s | No total limit exceeds 22 s, so only a stopped process leaves one |
| Provider answers | Read strictly: an unknown or missing field is a broken answer | A missing score must never read as zero |

### Audit, events and callbacks

| Topic | Choice | Reason |
|---|---|---|
| Audit entry (FR-011) | Actor the calling service, action `provider-<operation>`, outcome, reference the operation ID; provider, attempts, duration and provider reference as reason codes | The audit contract of `audit` has no fields for them, and it is not changed for one producer |
| Result events | Only `integration.e-signature-completed.v1`; other operations answer in their response | Only the signature provider sends a result later |
| Callback signature | HMAC-SHA256 over the timestamp, a full stop and the body, at most 5 minutes old; current and next key; 20 callbacks a second | PRD-002 FR-019 |
| CSRF check | A request under `/v1/callbacks/` passes it only with the header `X-Provider-Signature` and without a cookie; any other state-changing callback request is refused | A browser cannot add the header to a cross-site request. The signature over the body is verified before anything happens. Stricter than "not applied to callbacks" as first built. SonarQube reports both as disabled protection (S4502): [DEC-026](DEC-026-callback-csrf-finding.md) |
| Images | `GET {document}/v1/read-grants/{grant}/content` with the client-credentials token of `integration`; one single-use grant for each attempt; the image is streamed and never stored | SAD-001 and FR-014. This is the contract `document` must offer |
| Records | The operations of an application are erased at the end of its record period unless held, as in `application` (DEC-023) | PRD-003 FR-022 |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | The retry is outside the breaker: the breaker counts each attempt (FR-003). An open breaker is not retried |
| PAT-018 Retry / Rate Limiter | Each attempt takes a permit and none waits for one: without a permit the answer is `UNAVAILABLE` (FR-008) |
| PAT-019 Retry / Bulkhead | A concurrency permit covers the whole call, waits between attempts included (FR-003 order) |
| PAT-021 Timeout / Retry | The total limit bounds every attempt and wait together (PRD-002 limits) |

```pattern-decision
{"service": "integration", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "integration", "relationship": "PAT-018"}
```

```pattern-decision
{"service": "integration", "relationship": "PAT-019"}
```

```pattern-decision
{"service": "integration", "relationship": "PAT-021"}
```

### Test evidence

`services/integration/integration-tests.json` marks the conditional rules that do not apply, each with
its reason.

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| PRD-002 goal of real providers, AC-004 against Fineract, AC-014, AC-016 | No real provider client is built. A signature from the simulator does not verify against a certificate chain, and changing the signature provider has not been tested because there is one |
| AC-010 | The simulator answers "not authentic" as a successful check with `authentic: false`, and consent is a required reference in the request; VNeID consent is not verified against `application` |
| AC-002, AC-006, AC-009, AC-018, NFR-001 to NFR-004 | No load test: added time, isolation under load, the request rate at the provider and throughput are not measured. No metric separates the provider's time from the adapter's |
| FR-022, AC-001 | Only `email` has two implementations, and there is no shared abstract contract test per capability that a second client would extend |
| FR-008 with more instances | The request rate is counted in each instance; one instance runs |
| PRD-002 FR-014 | `document` does not exist; the image contract is assumed and tested against a stand-in |
| NFR-007 | The connection to the simulator and to `document` uses TLS in the local stack; tests use plain HTTP. Traces and metrics are sent without TLS, as for `audit` |
| FR-012 secret store | Credentials come from the environment of the local stack, not from OpenBao |
| Onboarding callers | No service calls `integration` yet, so no end-to-end journey has run |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and push
to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | One place for every outside system; no provider data kept; failures are explicit | The first release talks to a simulator, so PRD-002 is not fully met | FR-001 to FR-013, FR-015 to FR-025 against simulators; gaps above |
| Real clients first | Early proof against the products | Weeks of provider work before any service can use an adapter | Same |
| Storing results for repeated requests | A repeat returns the data | Personal data in the database, which FR-010 forbids for raw payloads | FR-005 |

## Anti-patterns

- Logging a request, a response or a provider's error text.
- Retrying an operation that is not safe to repeat, or repeating it under a new reference after `OUTCOME_UNKNOWN`.
- Putting a simulator class or endpoint into the service image.

## Verification

- `./mvnw --batch-mode verify` in `services/integration` runs the tests of every operation against the
  simulator, the failure behavior, callbacks, permissions, jobs, messaging and relay.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
