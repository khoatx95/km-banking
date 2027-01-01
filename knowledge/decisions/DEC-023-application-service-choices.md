# DEC-023: Implementation choices of the application service

## What

Choices that building the `application` service needed and that no earlier record or architecture
document makes.

- Status: decided
- Conflict / relationship IDs: PAT-021 (Timeout / Retry)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) names `application` and the data it owns, and
[SAD-003](../../docs/architecture/SAD-003-data-platform.md) the rules that every store and topic follows.
Neither fixes the operations, the callers, the merge of data sources or the limits that the code needs.

## Where

`services/application/`.

## When

Release 0.1.0 of `application`. Revisit the operations and callers when `onboarding`, `ekyc` and the
services that read customer data are built, because they are its only callers.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its suggestion and
to record the decisions. The tables hold what Claude chose.

### Order of work

| Topic | Choice | Reason |
|---|---|---|
| Order | `application` is built before `onboarding`, unlike the build order of SAD-001 | It calls no other service and needs only `audit`, which exists. The order is a delivery sequence, not an architecture choice |

### Operations and data

| Topic | Choice | Reason |
|---|---|---|
| Operations | Record and list consent; write a version of the data; read the current data and the history; replay dead letters | PRD-001 FR-013 to FR-015 |
| Who writes what | `ekyc` writes `CHIP` and `OCR` values, `onboarding` writes `CUSTOMER` values and consent | The service that has the evidence says where a value came from |
| Who reads | The history only `onboarding`; the current data the onboarding services that need it | Least access |
| Caller identity | The client of the service token (`azp`), in an allow-list for each operation; an operator's role for the replay | SAD-001 Security |
| Consent | Without `DATA_PROCESSING` no `CUSTOMER` value and without `IDENTITY_DOCUMENT` no `CHIP` or `OCR` value is accepted | PRD-001 FR-014 |
| Precedence | `CHIP` over `CUSTOMER` over `OCR`; the customer changing a chip value is refused; a weaker value is ignored | PRD-001 FR-015 |
| Idempotency | Both `POST` operations need `Idempotency-Key`; the key is kept with a keyed HMAC of the request | PRD-001 FR-004; the digest of identity data is not readable without the key |
| Encryption | All values of a version are one AES-256-GCM column; the key version leads the ciphertext and the row is its additional data | PRD-003 FR-004; a value cannot be moved to another row |
| Search hash | None | Nothing searches by identity value |
| Keys | From the environment; several versions may be read, one writes | Rotation without rewriting rows |
| Erasure | A `security definer` function; the runtime role can neither change nor delete a consent or a version | The record period, not the service's code, decides what may go |
| Paging | Oldest first, at most 100 a page | The history reads in the order it happened |
| CSRF check | On. The resource server exempts requests with a bearer token; a state-changing request without one is answered 401 | The API has no cookie login, and the check is not turned off to say so |
| Request size | At most 16 KiB; larger or unsized requests answer 413 | The largest valid request is far smaller |
| Database limits | Pool of 10; 5 s for a connection, 5 s for a lock, 10 s for a statement; a timeout answers 503 | As in `audit` (DEC-022) |

### Consuming and jobs

| Topic | Choice | Reason |
|---|---|---|
| Events read | `onboarding.status-changed.v1`, `provisioning.account-closed.v1`, `audit.legal-hold-changed.v1` | The end of the record period and holds (PRD-003 FR-022) |
| Retries | 3, after 1, 5 and 25 s, then `application.<topic>.dlt`; an invalid event goes there at once | SAD-003 Consuming |
| Replay | A listener that is stopped until an operator asks and stops when idle | As in `audit` |
| Jobs | A checkpoint each minute; erasure at 02:30 UTC; clean-up at 03:00 UTC | SAD-003 |

For PAT-021 there is no single deadline over all attempts of one event: each statement is bounded, the
backoff adds 31 s, and an event delivered again after the poll interval is ignored by the inbox.

```pattern-decision
{"service": "application", "relationship": "PAT-021"}
```

### Test evidence

`services/application/integration-tests.json` marks the conditional rules that do not apply, each with its
reason: for example, the service has no refresh token, optimistic lock, feature flag, worker pool or
command execution.

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| NFR-006, TLS for each connection | Traces and metrics are sent without TLS, as for `audit` |
| NFR-006, AES-256 for volumes and backups | Volumes and backups are not encrypted by the stack |
| PRD-001, the operations that use the data | No service calls `application` yet, so no end-to-end journey has run |
| Keys in the key service | The column and digest keys come from the environment of the local stack, not from OpenBao (DEC-020 plans key wrapping for `document`) |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and push
to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | The data is unreadable in the database and its copies; history cannot be rewritten by the service | A person with the keys and the database reads everything; no search by identity value | PRD-001 FR-013 to FR-015, PRD-003 FR-001 to FR-004 |
| A column for each field | Search and partial updates in SQL | More ciphertexts, one more search hash | Same |
| Callers as Keycloak roles | Roles in one place | A second name for the client that the token already states | Same |

## Anti-patterns

- Logging or auditing a value of the data: audit events carry only codes and references.
- Granting `update` or `delete` on `consent` or `customer_data_version` to the runtime role.
- Letting a caller choose the source of a value it does not own.

## Verification

- `./mvnw --batch-mode verify` in `services/application` runs the tests of the contract, permissions,
  encryption, messaging, jobs and relay.
- `./scripts/check-policies.sh` checks that the relationship above is cited by `architecture.json`.
