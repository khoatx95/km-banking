# DEC-029: Implementation choices of the document service

## What

Choices that building the `document` service needed and that
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) and
[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-019 (Retry / Bulkhead), PAT-021
  (Timeout / Retry)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

PRD-001 FR-020 to FR-022 and FR-041 say which files are kept, that they are read with one-time grants
and that the customer signs the terms they saw. They do not name the object store, the encryption, the
form of the terms or what happens when a signing cannot go on.

## Where

`services/document/`, `deploy/local/`, `scripts/deliver-local.py`, `scripts/object_storage.py`,
`config/conftest/policy/dependencies.rego` and the duplication settings of SonarQube.

## When

Release 0.1.0 of `document`. Revisit the store and the key service when the bank names its platform,
the terms when it gives its legal text, and the signed file when a real signing provider exists.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its suggestion
and to record the decisions. The tables hold what Claude chose.

### Checks and results

| Topic | Choice | Reason |
|---|---|---|
| Object store | SeaweedFS through its S3 API, its own instance with one credential that only `document` holds, on its own internal network, with TLS | SAD-001 asks for a private store. An S3 API lets the bank use another store without a change of code |
| Callers' tokens | `integration` and `document` ask Keycloak for a token of one audience each, with the client's optional scope; delivery now creates the client of `integration` | Without the scope a token does not name its receiver and is refused |
| S3 client | AWS SDK for Java (`software.amazon.awssdk:s3`) with its plain HTTP client, a new approved dependency group | A maintained client of the API; signing requests by hand is error-prone |
| Encryption | AES-256-GCM in the service; a random data key for each application, wrapped by the transit engine of OpenBao with the key `document-data`; the application and file IDs are authenticated with the content | DEC-017 Q2: deleting the wrapped key erases every file of the application, also in copies |
| Integrity | The SHA-256 of each file is stored and checked on every read; that of its encrypted bytes is stored for the backups | A changed object is never given out, and a backup checks what it copies without any key |
| Object keys | A new random key for each upload attempt; the first one to finish is recorded and the others are deleted | Two uploads of one file at once would otherwise leave an object that does not match its record |
| Types | Told from the first bytes: JPEG and PNG for images, a JSON object for the chip data. At most 10 MB and 30 uploaded files for an application | What the sender says is not evidence |
| Consent | Each kind names its consent, read from `application` at upload | PRD-001 FR-009 |
| Read grant | A random secret of 256 bits, stored as its SHA-256; names one file and one reader; 60 seconds; used by one conditional update. `ekyc` may name itself or `integration`, `review` only itself | FR-021 |
| Reads at once | At most 10 reads hold a file in memory; the next one is refused with 503 before its grant is used | A grant must not be lost to a full service |
| Terms | Each version is configuration: text, approver, approval time; registered with the SHA-256 of the text; changed words under one version stop the start | FR-041, SAD-001 Versioned policies |
| Shipped terms | A placeholder text, version `local-1`, for the local stack and tests only; this record is its approver | The bank has given no text |
| Signing | The command names version and digest. The service signs only what it holds, through `integration` with the applicant's name; on the result it asks for the evidence, stores the text and the evidence, and only then publishes `terms-signed` | FR-022: the event must not be ahead of the file |
| Signed file | The text of the terms and, beside it, the provider's signature and certificates as JSON; not a PDF with an embedded signature | A signed PDF needs a provider that returns one |
| A step that cannot be done | Nothing is published; `onboarding` sends the command again, and a job finishes confirmed signings every 30 seconds | SAD-001 One owner for retries |
| Void | All signings of the application are marked void; their files stay | PRD-001 FR-010; the record of what was signed remains |

### Calls and records

| Topic | Choice | Reason |
|---|---|---|
| Time limits | 5 s for `application`, 12 s for `integration` | As in `screening` (DEC-028) |
| Breakers | One for each of `application`, `integration`, the key service and the object store | A failing dependency is not called by every request |
| Kafka batch | At most 8 records in one poll | As in `screening` |
| Records | As the other onboarding services. Erasure deletes the data key and the rows in one transaction; the objects are deleted afterwards, until the store confirms | PRD-003 FR-022, FR-023 |
| Copied platform code | Listed in `sonar.cpd.exclusions` | DEC-013 K5 allows no shared library |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | They do not compose: calls behind a breaker are not retried in place. Retried work is Kafka consumption, the commands `onboarding` sends again and the jobs |
| PAT-019 Retry / Bulkhead | The bulkhead covers reads for callers only, which are not retried, so no retry holds a permit |
| PAT-021 Timeout / Retry | A call has one attempt with its time limit. A consumed event has four attempts with pauses of 1, 5 and 25 s, each bounded by the database timeouts |

```pattern-decision
{"service": "document", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "document", "relationship": "PAT-019"}
```

```pattern-decision
{"service": "document", "relationship": "PAT-021"}
```

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| FR-022 with a real provider and legal text | Simulator behind `integration`; placeholder terms; no signed PDF |
| Malware in uploaded files | No scan |
| Rotation of data keys | A rotated wrapping key applies to new data keys only; old ones are not rewrapped |
| Orphan objects | An upload that fails after the store accepted the object leaves it in the store; nobody can read it once the application is erased |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | The store holds nothing readable; erasure works by deleting a key; another S3 store fits | The service holds a file in memory to encrypt it; one more component to run | FR-020 to FR-022 and FR-041; gaps above |
| Encryption by the store | Less code | The store operator reads every file, and erasure depends on each copy being deleted | DEC-017 Q2 unmet |
| Files in PostgreSQL | No object store | A database that grows by images; backups hold them in the clear unless encrypted the same way | SAD-001 unmet |

## Anti-patterns

- Giving a file out without a grant, or for a grant used before.
- Publishing `terms-signed` before the signed file is stored.
- Signing a text whose digest the command does not name.
- Logging a grant, a key or file content.

## Verification

- `./mvnw --batch-mode verify` in `services/document` runs the unit tests of the rules and the
  integration tests of files, grants, signing, security, failures, records and relay, on real
  PostgreSQL, Kafka, SeaweedFS and OpenBao.
- `python3 scripts/test-deployed.py document --all` tests the image in a throwaway stack.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
