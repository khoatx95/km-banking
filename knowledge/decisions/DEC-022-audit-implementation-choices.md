# DEC-022: Implementation choices of the audit service

## What

Choices that building the `audit` service needed and that no earlier record or architecture document makes.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-021 (Timeout / Retry)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

[SAD-003](../../docs/architecture/SAD-003-data-platform.md#parts-of-the-audit-service) names the parts of
`audit`, its tables and its contracts. It does not fix every format, limit and job time that the code needs.

## Where

`services/audit/` and the Debezium connector template `deploy/local/connect/connector.json`.

## When

Release 0.1.0 of `audit`. Revisit the retry and timeout budgets after the load test, and the partition range
before 2038.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with the whole suggestion
and to record the decisions. The tables hold what Claude chose.

| Topic | Choice | Reason |
|---|---|---|
| Hash input | SHA-256 of the previous hash and a JSON text with a fixed field order, written by the domain itself; times are cut to microseconds | The database keeps microseconds, so the hash can be computed again from what is read back |
| Recording time | Never earlier than the head of the chain | Month partitions follow the chain order |
| Partitions | One a month from December 2026 to December 2037, and a default partition | A whole month can be removed |
| Removal | A `security definer` function that only the role `audit_retention` may execute; it never takes a month younger than 1,827 days or with an application that has not ended or is held | The runtime role stays unable to delete an entry |
| Signatures | One file for each day, created once; signed at 23:40 UTC, retried every hour at :55, verified at 01:10 UTC | SAD-003 Signatures; a failed signature is retried the same day |
| Legal hold reasons | `COURT_ORDER`, `REGULATOR_REQUEST`, `DISPUTE`, `FRAUD_INVESTIGATION`, `MATTER_CLOSED`, and a case reference | No free text, so no personal data enters the log |
| Confirmations by services | The audit actions `legal-hold-applied` (reference: request ID) and `application-erased` | The confirmation is itself an audit entry, so no second channel is needed |
| Record periods | `onboarding.status-changed.v1` carries `status` and `decisionMade`; `provisioning.account-closed.v1` carries `closedOn` | The least that PRD-003 Record periods needs |
| Dead-letter replay | A listener that is stopped until an operator asks, stops when idle, and never starts with a restart | A broken event must not loop |
| Search SQL | Composed only from fixed conditions; every value is bound | Each search keeps the use of its index |
| Database limits | Pool of 10; 5 s to get a connection, 5 s for a lock, 10 s for a statement; a timeout answers 503 | No request waits without an end |
| Request size | At most 16 KiB; larger or unsized requests answer 413 | The largest valid request is far smaller |
| Actions of `audit` itself | Appended to the chain in the transaction of the action, numbered by the same kind of audit sequence; not sent over Kafka | The entry and the action commit or fail together |
| Heartbeat | The connector writes to `<service>.heartbeat.<service>`, and excludes the `heartbeat` prefix of logical messages from publication | Without the exclusion the messages go to a topic that does not exist and stop the connector |
| Connector order | Registered after the migrations of the service | The publication is created by a migration |
| Codecs | `lz4-java` 1.11.4 and `snappy-java` 1.1.10.9 override the versions of `kafka-clients` | The bundled versions have known HIGH vulnerabilities |

### Deployment

| Topic | Choice | Reason |
|---|---|---|
| TLS of the API | The service serves TLS with a certificate of the local authority; its health probe trusts only that authority | NFR-006; the probe checks the port that callers use |
| Telemetry | Traces and metrics go to Jaeger and Prometheus over plain HTTP on the `services` network | Neither has TLS in the local stack; see the gap below |
| Topics | `audit` declares only the topics it owns; a source's topics appear when the source is delivered | SAD-003 Contracts |
| Search flag | Delivery turns the search API on | The search passes its tests; the flag stays for turning it off |
| Signature backup | Every backup copies the new signature files into the backups volume, never over a copy | SAD-003 Signatures: the directory is part of the daily backup |
| Malformed requests | Multipart requests are not parsed; an unreadable query string answers 400 | Contract fuzzing found that both gave 500 |
| Deployed tests | The throwaway stack gets the platform with a fresh authority, a second Kafka identity that writes as a source, jobs every few seconds and port 28201; fuzzing runs once per role | The daily jobs, the key service and the relay run during the tests |

### Retry, circuit breaker and timeouts

| Call | Time limit of one attempt | Retries | Circuit breaker |
|---|---|---|---|
| Key service (login, sign, verify) | 2 s to connect, 5 s to read | None in the call; the signing job runs again every hour | 50% of the last 10 calls, at least 5; open 30 s; 2 trial calls |
| Recording a batch | 5 s for a lock, 10 s for a statement | 3, after 1, 5 and 25 s, then the dead-letter topic | None |

For PAT-016 the breaker is inside any retry, so it sees each attempt. For PAT-021 there is no single deadline over all
attempts of a batch: each statement is bounded, the backoff adds 31 s, and a batch that outlives the poll interval of
the consumer is delivered again and ignored by the inbox.

```pattern-decision
{"service": "audit", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "audit", "relationship": "PAT-021"}
```

### Test evidence

`services/audit/integration-tests.json` marks 23 conditional integration test rules as not applicable, each with its
reason: for example, the service has no refresh token, optimistic lock, worker pool or command execution.

### Gaps that are not approved exceptions

These requirements are not met by this release. No exception is approved; each needs work or a decision of the
user.

| Requirement | Gap |
|---|---|
| NFR-006, TLS for each connection | Traces and metrics are sent without TLS. They hold no personal data and stay on the local Docker network |
| NFR-006, AES-256 for volumes and backups | Neither the volumes nor the backups are encrypted by the stack; only the disk encryption of the machine covers them |
| FR-025 | Backups are not encrypted by the stack (the row above) |
| NFR-005, AC-014 | The load test with 500 million entries has not run |

### Backups and the restore check

Added later on 2026-12-29, when the user asked to close the backup and restore-drill gaps. Claude chose
these under the same delegation.

| Topic | Choice | Reason |
|---|---|---|
| Check of a restored copy | A second entry point of the service, run by the restore drill in a one-off container; it reads only | One implementation of the hash input; the service itself would consume events into the copy |
| What it checks | The chain to the head of the copy, each signature, and that every day signed before the backup lies inside it | A backup ends where it was taken |
| Which signatures | The copies in the backups volume | A real restore has these |
| Which release checks | The one being delivered | The deployed one may not have the check |
| Delivery backups | At most 5, and none older than 35 days; every other backup 35 days | DEC-019 Q6 |
| Alert | `scripts/backup.py` sends the newest dump's time to Prometheus, which alerts after 26 hours or without any | The backup job runs on the host, and no component sees it otherwise |
| Schedule | Delivery installs the LaunchAgent for a service whose backups expire | FR-025 needs a daily backup without an extra step |

The alert shows on the Prometheus page only, and only while the stack runs; expiry likewise needs the machine
on and Docker running.

### User decision

On 2026-12-29 the user answered "Go ahead for all with your suggestion then record your decisions / Commit
and push to dev when done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | One writer, one chain and one path for events; nothing but the retention function can delete | An administrator of the database can rewrite entries, and only the daily signature shows it | PRD-003 FR-015 to FR-026 |
| Retry outside the breaker inside the signing call | A short fault is bridged within seconds | A second retry layer over the hourly job | Same |
| A canonical JSON library for the hash input | A published canonical form | One more dependency in the domain | Same |

## Anti-patterns

- Changing the field order or a format of the hash input: every stored hash would then differ.
- Granting `update`, `delete` or `truncate` on `audit_entry` to the runtime role.
- Starting the replay listener without an operator's request.

## Verification

- `./mvnw --batch-mode verify` in `services/audit` runs the tests of the chain, the permissions, the signatures,
  the replay, the timeouts and the relay.
- `./scripts/check-policies.sh` checks that the two relationships above are cited by `architecture.json`.
