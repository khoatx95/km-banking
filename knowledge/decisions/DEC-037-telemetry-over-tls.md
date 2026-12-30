# DEC-037: Traces and metrics over TLS

## What

How traces and metrics are encrypted on their way, which
[PRD-003](../../docs/prd/PRD-003-data-platform.md) NFR-006 requires for data in transit.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2026-12-30
- Decided: 2026-12-30
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: closes the NFR-006 gap for traces and metrics that
  [DEC-022](DEC-022-audit-implementation-choices.md),
  [DEC-023](DEC-023-application-service-choices.md) and
  [DEC-035](DEC-035-backup-encryption.md) record

## Why

The services sent traces to Jaeger and metrics to Prometheus as plain HTTP on the Docker network.
NFR-006 asks for TLS 1.2 or later for all data in transit.

## Where

`deploy/local/compose.yaml`, `scripts/platform_local.py`, `scripts/backup.py` and
[deploy/local/README.md](../../deploy/local/README.md). No service code changes: both exporters of
Spring Boot take an SSL bundle.

## When

The local deployment and the throwaway test stacks, from the next delivery of each service.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its
suggestion and to record the decisions. The table holds what Claude chose.

| Topic | Choice | Reason |
|---|---|---|
| Certificates | One each for Jaeger and Prometheus from the local authority, in volumes of their own | The same authority as every other certificate of the platform |
| Receivers | Jaeger's OTLP receivers and the whole web server of Prometheus serve TLS only | A plain port left open would let a wrong setting send in the clear unnoticed |
| Senders | Each service trusts the local authority alone, through the SSL bundle `telemetry` | A certificate of another authority is refused |
| Jaeger's page | Plain HTTP on `127.0.0.1` | The browser and the server are the same machine; nothing crosses a network |
| Prometheus's health check | `promtool check ready` with the local authority | The image's `wget` does not check certificates |

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| Who may send | TLS encrypts and names the receiver; a container on the network can still send traces and metrics without identifying itself |
| Services delivered before | They send plain HTTP, which is now refused, until they are delivered again |
| Verification in CI | The deployed tests do not check that traces and metrics arrive |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the table.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| TLS at Jaeger and Prometheus | No new component | Each has its own way to configure it | NFR-006 in transit |
| A collector with mutual TLS in front | Senders are identified; one place to configure | One more service to run and watch | NFR-006; more than it asks |
| Keep plain HTTP on an internal network | Nothing to build | Data in transit in the clear | NFR-006 unmet |

## Anti-patterns

- Turning off certificate checks to make a sender connect.
- Leaving a plain receiver open next to the encrypted one.

## Verification

- On 2026-12-30 a throwaway stack of `notification` showed: Prometheus held its metrics and Jaeger
  listed the service after they were sent over TLS, and a plain request to either receiver was
  refused.
- `python3 scripts/test-backup.py` checks that the backup job posts over `https` and trusts the local
  authority alone.
