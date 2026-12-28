# DEC-016: Onboarding service architecture

## What

Three choices that the digital onboarding and eKYC architecture diagram leaves open: how the durable
workflow is built, how the orchestrator exchanges commands and results with the other services, and
how the integration adapters are deployed.

- Status: decided
- Conflict / relationship IDs: [PAT-003](../patterns/12-pattern-conflicts.md),
  [PAT-009](../patterns/12-pattern-conflicts.md), [PAT-029](../patterns/12-pattern-conflicts.md),
  [PAT-032](../patterns/12-pattern-conflicts.md), [PAT-050](../patterns/12-pattern-conflicts.md),
  [PC-009](../principles/12-principle-conflicts.md), [PC-015](../principles/12-principle-conflicts.md)
- Opened: 2026-12-28
- Decided: 2026-12-28
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

Confirmed by the user's diagram of 2026-12-28:

- one orchestrator owns each application, with durable state, timers, retries and compensation, and
  is the only writer of the application status. This settles PAT-003: orchestration, not
  choreography;
- the orchestrator exchanges "commands and results" with nine services;
- every outside system sits behind an adapter with a timeout, retry and circuit breaker, so that it
  can fail or be replaced on its own;
- the data platform has PostgreSQL with an outbox table and Kafka. It shows no workflow engine.

Existing rules that apply: each service owns its database
([DEC-013](DEC-013-factory-rules.md#rules) K9), services share no library (K5), calls between
services go through a circuit breaker (K7), and a new Maven group needs approval (K23 Q2).

The first onboarding service depends on Q1 and Q2, and the first external integration on Q3.

## Where

- [PRD-001](../../docs/prd/PRD-001-onboarding-core.md) (Q1, Q2) and
  [PRD-002](../../docs/prd/PRD-002-integration-adapters.md) (Q3).
- The services those documents name, once they exist under `services/`.

## When

Applies to the individual-customer onboarding flow only. Revisit Q1 when a second long-running
workflow appears or a workflow definition changes more than once a month. Revisit Q3 when one
adapter needs its own release schedule or scaling.

## How

### Recommendation and question

**Q1. How is the durable workflow built?**

- **A: a state machine in the `onboarding` service (recommended).** Status, timers, the inbox and
  the outbox are tables in its PostgreSQL database, so one local transaction changes the status and
  records the next command. It matches the diagram and adds no component or Maven group. The
  service has to implement timers and workflow versions itself.
- **B: Temporal.** Durable timers, retries and history are built in. It adds a server with its own
  database, the `io.temporal` Maven group and a deterministic programming model.
- **C: an embedded BPMN engine, such as Flowable.** Process diagrams are executable. It adds a Maven
  group and engine-owned tables that must be reconciled with the Flyway and SQL conventions.

**Q2. How do the orchestrator and the other services exchange commands and results?**

- **A: Kafka for steps that finish later, REST where the customer waits (recommended).** eKYC,
  screening, risk decision, case review, provisioning and notification use events through the outbox
  and an idempotent consumer. One-time password checks and data capture use REST. A stopped service
  delays an application instead of failing it. There are two styles to operate.
- **B: REST only.** Simpler contracts and tracing. The orchestrator has to poll or keep retrying
  whenever a service is down.
- **C: Kafka only.** One style. The customer waits for a message round trip after typing a
  one-time password.

**Q3. How are the integration adapters deployed?**

- **A: one `integration` service with isolated adapters (recommended).** Each adapter has its own
  connection pool, concurrency limit, circuit breaker, credentials and feature flag. It matches the
  separate layer in the diagram, and the telco and core banking clients, which two services need,
  exist once. All adapters share one deployment, and each external call has one extra hop.
- **B: inside each consuming service, in `adapter.out`.** No extra hop, and each service holds only
  its own credentials. The telco and core banking clients are written twice, because services share
  no library (K5).
- **C: one service per external system.** The strongest isolation. It adds six deployables instead
  of one.

Question: do you accept option A for Q1, Q2 and Q3?

Work that can proceed meanwhile: OpenAPI and AsyncAPI contracts, domain models, and the rules of
each service that do not depend on transport.

### User decision

On 2026-12-28 the user decided:

- **Q1: A**, a state machine in the `onboarding` service.
- **Q2: A**, Kafka for steps that finish later and REST where the customer waits.
- **Q3: A**, one `integration` service with isolated adapters. The user first chose C, one service per
  external system, and returned to A after learning that PRD-002 would have to be split.

The user also decided these points of the onboarding PRDs. No further rationale was given unless it
is stated here.

| Topic | Decision |
|---|---|
| Purpose | A learning project that holds test data only and never real customer data |
| Customers | Vietnamese citizens aged 18 or over with a chip ID card |
| Credential | Passkey |
| Screening repeated after signing | Provisioning continues without a new signature when the terms are unchanged |
| Thresholds, watchlists and risk rules | Versioned configuration with a recorded approval, not values in the PRD |
| One-time password limits, consent before images, two-person review | Confirmed; the user states that compliance has already confirmed them |
| Volume, time and success targets | Accepted as initial targets |
| Core banking | Apache Fineract, with the application ID as external reference; the lost-response test passes before its flag is turned on |
| Other providers | VNPT eKYC, OpenSanctions yente and EU Digital Signature Service; simulated national ID and telco |
| Push and email | Both become adapters: Firebase Cloud Messaging and Mailpit; the app confirms receipt of a push message |
| Release and sign-off | 0.1.0; the repository owner is reviewer, security reviewer and approver, so the security review is not independent |

Scope: release 0.1.0 in the local stack. The providers are chosen for learning; a launch to real
customers needs a new choice.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 A: own state machine | One transaction for status, timer and command; no new component | Timers and versioning are own code | Durable state, timers, retries, compensation |
| Q1 B: Temporal | Mature timers, retries and history | New server, database and Maven group | Same, with a second store of workflow state |
| Q1 C: embedded BPMN | Executable process diagrams | Engine tables outside the SQL conventions | Same, if the tables are accepted |
| Q2 A: Kafka and REST | A stopped service delays instead of failing | Two styles to operate | Commands and results; immediate answers |
| Q2 B: REST only | One simple style | Polling and long retries in the orchestrator | Commands and results |
| Q2 C: Kafka only | One style | Slower interactive steps | Commands and results |
| Q3 A: one service | Clients written once; matches the diagram | Shared deployment; holds every provider credential | Fail and be replaced alone through isolation in the process |
| Q3 B: in each service | No extra hop; narrow credentials | Two clients duplicated | Fail and be replaced alone |
| Q3 C: six services | Strongest isolation | Six deployables to run | Fail and be replaced alone, also by deployment |

## Anti-patterns

- Letting any service other than the orchestrator write the application status.
- Sharing one thread pool or circuit breaker between adapters under Q3 A.
- Retrying in both the orchestrator and the adapter without one combined attempt budget.
- Treating the learning providers as approved for real customers.

## Verification

- `python3 scripts/check-docs.py` checks this record and its index row.
- PRD-001 and PRD-002 carry this decision. Before the first service is built, add any new Maven group
  to `config/conftest/policy/dependencies.rego`, and declare the patterns in each service's
  `architecture.json`.
- Restart the orchestrator between a status change and its command, and check that the command is
  still sent once in effect. Stop one provider and check that the other adapters keep their targets.
