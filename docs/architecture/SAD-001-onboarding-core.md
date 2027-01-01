---
id: SAD-001
title: Onboarding Core Architecture
prd: PRD-001
status: approved
owner: Repository owner
reviewers:
  - Repository owner (security review)
approvers:
  - Repository owner
approved_at: 2026-12-29
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-010
  - DEC-011
  - DEC-013
  - DEC-016
  - DEC-017
  - DEC-018
  - DEC-019
tags:
  - onboarding
  - ekyc
---

# SAD-001: Onboarding Core Architecture

## Overview

This document describes how the ten services of the onboarding core meet
[PRD-001](../prd/PRD-001-onboarding-core.md). [SAD-002](SAD-002-integration-adapters.md) describes the
adapters to outside systems, and [SAD-003](SAD-003-data-platform.md) the databases, events, files and
audit log that every service here uses.

The design has one central idea: `onboarding` is a saga orchestrator with a persistent state machine.
It alone changes the application status. The other nine services each own one capability, answer
commands, and never call the next step themselves.

```mermaid
flowchart TD
  APP["Mobile BFF"] -->|"steps and status"| ORC["onboarding"]
  APP -->|"challenge, step token"| IDN["identity"]
  APP -->|"file upload"| DOC["document"]
  APP -->|"push receipt"| NOT["notification"]
  STAFF["Review console, operators"] --> REV["review"]
  STAFF -->|"retry or abandon"| ORC
  ORC -->|"REST: customer waits"| IDN
  ORC -->|"REST: customer waits"| APL["application"]
  ORC <-->|"Kafka: commands and results"| CHK["ekyc, screening, risk, review"]
  ORC <-->|"Kafka: commands and results"| FIN["document, provisioning, notification"]
  CHK -->|"REST: read by reference"| APL
  CHK -->|"REST"| INT["integration (SAD-002)"]
  FIN -->|"REST"| INT
  IDN -->|"REST"| INT
```

## Constraints

These points are decided and not reopened here.

| Constraint | Source |
| --- | --- |
| Own state machine in `onboarding`; Kafka for steps that finish later, REST where the customer waits | [DEC-016](../../knowledge/decisions/DEC-016-onboarding-service-architecture.md) Q1, Q2 |
| Hexagonal structure in each service, one directory under `services/`, no shared library | [Code architecture](../../knowledge/architecture/01-code-architecture.md), [DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K5 |
| One PostgreSQL database per service, reachable only by its owner | DEC-013 K9 |
| CloudEvents with JSON Schema in AsyncAPI, validated by the consumer at runtime | [DEC-010](../../knowledge/decisions/DEC-010-event-contracts-and-broker.md), [DEC-011](../../knowledge/decisions/DEC-011-event-payload-checks.md) |
| Calls to another service pass a circuit breaker | DEC-013 K7 |
| Keycloak for staff and service tokens; a customer starts again on another device | [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md) Q1, Q2, Q5 |
| Local stack only, test data only | [DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md) |

## Building Blocks

### Services

All services use Java 21 and Spring Boot, store current state (`crud`) and declare the communication
styles `request-response` and `event-driven` in `architecture.json`.

| Service | Aggregate | Main tables besides outbox, inbox and audit sequence |
| --- | --- | --- |
| `onboarding` | Application workflow | `application_workflow`, `workflow_transition`, `workflow_command`, `workflow_timer`, `step_request` |
| `application` | Customer data | `customer_data_version`, `consent` |
| `identity` | Subject, one per verified phone number | `subject`, `phone_verification`, `device_binding`, `challenge`, `credential` |
| `document` | Application files | `application_key`, `stored_file`, `read_grant`, `signing` |
| `ekyc` | eKYC check | `ekyc_check`, `capture_attempt`, `policy_version` |
| `screening` | Screening check | `screening_check`, `possible_match`, `identity_hash`, `policy_version` |
| `risk` | Risk decision | `risk_decision`, `decision_input`, `policy_version` |
| `review` | Review case | `review_case`, `case_proposal`, `case_assignment` |
| `provisioning` | Provisioning request | `provisioning_request`, `provisioning_attempt` |
| `notification` | Message | `message`, `delivery_attempt` |

### Parts of the orchestrator

| Part | Package | Responsibility |
| --- | --- | --- |
| Transition table | `domain.model` | The states and transitions of PRD-001, one immutable table per workflow version; a pure function from state and event to state, commands and timers |
| Workflow service | `application.service` | Locks one application row, applies one transition, and writes status, timer, command and audit entry in one transaction |
| Step API | `adapter.in.web` | Customer steps, status resource and the operator actions |
| Result consumers | `adapter.in.messaging` | Validate, deduplicate and match a result to its open command |
| Timer job | `adapter.in.scheduling` | Every 10 seconds, claims due timers with `FOR UPDATE SKIP LOCKED` and applies them as events |

The domain has no Spring, Kafka or JPA type, so all transitions are tested without infrastructure.

### Workflow versions

Each row stores `workflow_version`. A release that changes the flow adds a transition table and keeps the
earlier ones. A table is removed only when no open application uses it. The build contains a test that
replays one recorded path for every version still present.

## Contracts

Every service publishes OpenAPI in `api/openapi.yaml` and AsyncAPI in `api/asyncapi.yaml`. The tables
name the interfaces between services; the contract files own the fields.

### REST

| Provider | Resource | Used by |
| --- | --- | --- |
| `onboarding` | Phone verification, applications, steps, status, cancellation | BFF |
| `onboarding` | Retry or abandon an application in `MANUAL_RECOVERY` | Operator |
| `identity` | Challenge and step token | BFF |
| `identity` | Phone verification, device binding, passkey registration | `onboarding` |
| `identity` | SIM owner check result, contact number | `risk`, `notification` |
| `application` | Consent, customer data versions | `onboarding` |
| `application` | Customer data and consent by application ID | `document`, `ekyc`, `identity`, `screening`, `provisioning`, `notification` |
| `document` | File upload | BFF |
| `document` | Read grants and file content | `ekyc`, `review`, `integration` |
| `ekyc`, `screening` | Check details with scores and possible matches | `risk`, `review` |
| `risk` | Decision details | `review` |
| `review` | Case queue, assignment, proposal, confirmation | Review console |
| `notification` | Receipt of a push message | BFF |

### Commands and results

PRD-001 lists the channels of the usual path. The paths for cancellation, compensation and exhausted
attempts need these as well:

| Purpose | Channel from `onboarding` | Result channel |
| --- | --- | --- |
| Void the signed terms | `onboarding.terms-void-requested.v1` | `document.terms-voided.v1` |
| Close account and customer record | `onboarding.closure-requested.v1` | `provisioning.account-closed.v1` |
| Disable the credential | `onboarding.credential-disable-requested.v1` | `identity.credential-disabled.v1` |
| Attempts exhausted | none | `provisioning.attempts-exhausted.v1` |

Three rules hold for every command and result:

1. **References only.** A command carries the application ID, a `commandId` and references such as a check ID.
   The receiver reads the data it needs from the owner by REST, so no personal data enters Kafka.
2. **A stable `commandId`.** Sending a command again uses the same `commandId` in a new event. A receiver that
   already finished it publishes the stored result again; one that is still working does nothing.
3. **One open command per step.** A result is accepted only when its `commandId` is the open command of the
   current state. Every other result is recorded in `workflow_transition` with the reason and has no effect.

## Data

`onboarding` stores identifiers, states, times and neutral reason codes. It holds an opaque
`subjectId` from `identity` in place of the phone number.

| Rule | Mechanism |
| --- | --- |
| One open application per phone number | Partial unique index on `subject_id` where the status is not terminal |
| One writer per application | Row lock on `application_workflow` with a lock timeout, plus a version column |
| Same response for a repeated step | `step_request` with a unique key on application ID and `Idempotency-Key`, the SHA-256 of the body and the first response, written in the step's transaction |
| One open command per step | Partial unique index on `workflow_command` |
| No overwritten customer data | `customer_data_version` allows only inserts for the runtime role; each field carries its source |
| No second provisioning | Unique application ID in `provisioning_request` |
| One reviewer per case, two people per outcome | Unique open assignment; a check constraint that the two people differ |

Placement, encryption, retention and erasure are in [SAD-003](SAD-003-data-platform.md#data).

### Versioned policies

Thresholds and risk rules ship with `ekyc`, `screening` and `risk` as files that carry a version, an
approver and an approval time. A service registers each file with its content hash in `policy_version` at
startup and does not start when the approval is missing or a known version has other content. The bank's
blocklist holds data about people, so it is stored as keyed hashes in the `screening` database, imported by
one person and approved by another. Every check and decision stores the versions it used.

## Runtime View

### Starting and continuing

```mermaid
sequenceDiagram
  participant A as App and BFF
  participant O as onboarding
  participant I as identity
  participant P as application
  A->>O: start phone verification
  O->>I: create one-time password
  I-->>O: accepted
  Note over I: a worker sends the SMS after the commit
  A->>O: one-time password
  O->>I: verify
  I-->>O: subjectId
  A->>O: create application, with device public key and signed challenge
  O->>I: compare key with the bound key
  alt no open application
    Note over O: creates the application
    O->>I: bind key to application
    O-->>A: new application
  else open application, same device
    O-->>A: open application
  else open application, another device
    O-->>A: 409, an application is open on another device
  end
  A->>I: signed challenge
  I-->>A: step token for this application and device
  A->>O: consent, then customer data, with step token
  O->>P: store version
  P-->>O: version number
  O-->>A: status and next action
```

Sending an SMS can take 5 seconds, longer than the 500 ms limit of a step. `identity` therefore answers
after its commit, and a worker sends the message. The answer is the same whether or not the number is
known.

### Another device

A customer who verifies the phone number on another device learns only that an application is open. The answer has no
application ID, status or data. The customer then has two choices:

1. **Continue on the first device.** Nothing changes.
2. **Start again.** The app repeats the creation request with `replaceOpenApplication`. In one transaction `onboarding`
   cancels the open application with the event `customer-cancelled` and creates a new one, which is bound to the new
   device. From `PROVISIONING` on, this is refused with HTTP 409, like every cancellation.

The request names the customer's own phone verification and never an application. The other device therefore gets
no step token for the earlier application, and FR-012 and FR-017 hold for it without an exception. `notification`
sends the cancellation to the contacts of the earlier application, so its owner sees a cancellation by someone else.
An application without a bound device has no customer data yet; it binds the first device that returns.

### Automated checks

```mermaid
sequenceDiagram
  participant O as onboarding
  participant K as Kafka
  participant E as ekyc
  participant S as screening
  participant I as identity
  participant R as risk
  O->>K: ekyc-requested
  K->>E: command
  E->>K: check-completed
  K->>O: result
  par after the chip data is verified
    O->>K: screening-requested
    K->>S: command
    S->>K: check-completed
  and
    O->>K: phone-owner-requested
    K->>I: command
    I->>K: phone-owner-checked
  end
  K->>O: both results
  O->>K: decision-requested
  K->>R: command
  R->>R: read details from ekyc, screening and identity
  R->>K: decision-made
  K->>O: outcome
```

The SIM owner check needs the verified identity number, so it runs next to screening. The application stays
in `SCREENING_PENDING` until both results are stored. The event `screening-completed` of the PRD state
machine is raised by the second one.

### Signing and provisioning

Before it sends `onboarding.provisioning-requested.v1`, the orchestrator compares the time of the last
screening with 24 hours. An older result moves the application to `SCREENING_PENDING`. `provisioning`
checks the decision, the signed terms and the screening time again when it starts, because the command can
wait in the topic.

After a new approval the orchestrator compares the digest of the current terms with the digest that was
signed. The same digest leads to `PROVISIONING`, and another one to `SIGNING_PENDING`.

`identity` activates the passkey when it receives `onboarding.status-changed.v1` with `COMPLETED`, which only
`onboarding` can publish. Until then the credential is stored as inactive.

### Compensation

When an operator abandons an application, the orchestrator sends one command after the other and waits for
each result: disable the credential, close the account and customer record, void the terms. Each receiver
answers with success when there is nothing to undo. `COMPENSATING` has no other exit, so a command that gets
no answer is sent again without an end, and an alert is raised after 1 hour.

## Security

| Caller | Proof | Check in every service |
| --- | --- | --- |
| Customer | Step token from `identity`, valid for 5 minutes, bound to one application and one device key | Signature, audience, expiry, and equality of the token's application ID with the requested one; HTTP 404 otherwise |
| Staff | Keycloak token with a role, valid for 5 minutes | Signature, issuer, audience, expiry and the role for the operation; HTTP 403 without the role |
| Service | Keycloak token of the calling service, valid for 5 minutes | Signature, issuer, audience, expiry and the allow-list per operation; HTTP 403 for an unlisted service |

A missing or invalid token gets HTTP 401. Each endpoint accepts exactly one kind of caller, so a customer token is
useless on a staff or service endpoint.

### Tokens between services

Every service is one Keycloak client with its own secret and gets its tokens with the client credentials grant.

- **One audience per token.** A token names one called service. A service that receives it cannot use it elsewhere.
- **Two lists.** Keycloak issues a token only for the services that the caller may call, and the called service
  compares the client ID with the allow-list of the operation.
- **Local check.** The called service verifies the token with the published keys of Keycloak, which it caches. A call
  adds no request to Keycloak.
- **Renewal.** A caller keeps the token in memory and renews it 1 minute before it expires.

The connection uses TLS, and the caller checks the server certificate against the local certificate authority.

### Staff

The review console signs staff in through OpenID Connect with the authorization code flow and PKCE, and a second factor is
required. The roles are `reviewer`, `operator`, `auditor` and `compliance`. The rules for two people compare the
subject of the tokens, which is also the actor in audit entries and contains no name. Services depend only on the
issuer address and the role claim, so another OpenID Connect provider can replace Keycloak.

### Customers

`identity` issues a step token only after it verified a signature over a single-use challenge with the bound
device key. The other services verify the token locally with the public key of `identity`, so ownership
checks add no call between services.

- One-time passwords and phone lookups use HMAC-SHA-256 with a key held outside the database.
- The passkey is a WebAuthn credential with user verification required.
- The status resource maps internal reasons to neutral codes with an allow-list. An unknown reason becomes
  the general code and is logged.
- `review` returns masked values. Opening a value or an image is a separate request, which gets a read grant
  and writes an audit entry before the content is returned.

## Failure Handling

### One owner for retries

Three layers could repeat the same call, so each has its own limit
([PAT-050](../../knowledge/patterns/12-pattern-conflicts.md)):

| Layer | Repeats | Limit |
| --- | --- | --- |
| Adapter in `integration` | One provider call | Attempts and total limit of PRD-002, in seconds |
| Capability service | Nothing after `UNAVAILABLE`; it keeps the check open and acknowledges the command | None |
| `onboarding` | The command, after 1, 2, 4, 8, 16 and 32 minutes, then each hour, with jitter | 24 hours |

This gives about 29 sends in 24 hours. An operation with 3 attempts can thus reach its provider about 87
times for one application during a full-day outage, fewer when the circuit breaker is open.

A Kafka consumer retry is for faults of the consumer itself, such as a database error. A provider outage
never moves a command to a dead-letter topic.

### Failures and reactions

| Failure | Reaction |
| --- | --- |
| Process stops after a commit | The command is in the outbox, and the relay sends it without the service; timers are rows and fire late, not never |
| Capability service down for 24 hours | `step-timed-out` returns the application to `DRAFT` with its data |
| `provisioning` silent for 24 hours | The PRD has no way back to `DRAFT` here. The orchestrator raises `attempts-exhausted`, and the application moves to `MANUAL_RECOVERY` |
| Late `account-created` after that | Recorded without a status change; an operator retry finds the same account by reference |
| Unknown outcome of a creation | `provisioning` looks up the reference before each new request; see [SAD-002](SAD-002-integration-adapters.md#unknown-outcomes) |
| `identity` down | Steps fail with HTTP 503 and `Retry-After`; automated checks continue |
| Keycloak down | Calls continue with the tokens in memory for at least 1 and at most 5 minutes. After that, customer steps fail with HTTP 503 and `Retry-After`, commands stay open and are sent again, and staff cannot sign in |
| Push, SMS and email fail | `notification` records the failure; no other service waits for it |

## Deployment

Each service is one container with its own PostgreSQL container on the internal network `<service>-data`,
delivered as described in [local delivery](../../deploy/local/README.md). `onboarding` and `integration`
start with the feature flags off.

Order of building, so that each step can be tested without the later ones:

1. The platform parts and `audit` ([SAD-003](SAD-003-data-platform.md#deployment)).
2. `onboarding` with simulated capability services, then `identity` and `application`.
3. `integration` with simulated providers, then `document` and `ekyc`.
4. `screening`, `risk` and `review`.
5. `provisioning` and `notification`.

Every service joins the C4 model in the change that creates it.

## Requirement Coverage

| Requirement | How it is met |
| --- | --- |
| FR-001 | Partial unique index on `subject_id`; creation returns the open row to its bound device, and only the fact that it exists to another device |
| FR-002 | Only `onboarding` has the status table and the status channel; contracts of the other services have no such operation |
| FR-003 | One local transaction in the workflow service for status, timer, outbox and audit entry |
| FR-004 | `step_request` with key, body hash and stored response |
| FR-005, FR-006 | `workflow_timer` rows and the retry schedule in Failure Handling |
| FR-007 | Match on the open `commandId`; other results are recorded without effect |
| FR-008 | Status resource with an allow-list of neutral codes |
| FR-009 | Cancel transitions in the transition table, also used by a start on another device; HTTP 409 from `PROVISIONING` on |
| FR-010 | Compensation commands in reverse order with repeatable receivers |
| FR-011 | `workflow_version` and one transition table per version |
| FR-012 | Step token bound to application and device, checked in every service |
| FR-013, FR-015 | Insert-only `customer_data_version` with a source per field; the domain refuses a customer change to a chip field |
| FR-014 | `onboarding` offers the capture step only after consent; `document` checks the consent with `application` before it accepts the first file |
| FR-016 | `phone_verification` with keyed hash, expiry, entry counter and a send counter per number |
| FR-017 | `device_binding`, `challenge` and step token |
| FR-018 | `identity` calls the `telco` adapter and publishes match, mismatch or unavailable |
| FR-019 | Inactive `credential`, activated by status `COMPLETED` |
| FR-020 | Size limit while streaming, type detection from content, digest in `stored_file` |
| FR-021 | `read_grant` used once through an atomic update, with a 60-second expiry and an audit entry |
| FR-022 | `signing` stores the terms digest shown, the signed file and the evidence from the adapter |
| FR-023, FR-024 | `ekyc` combines the `national-id` and `ekyc-vendor` results with its approved thresholds |
| FR-025 | `ekyc_check` with scores, thresholds and model version; `capture_attempt` counts to 3 |
| FR-026, FR-027 | `screening_check` with list versions; keyed `identity_hash` for open applications and the core banking lookup for existing customers |
| FR-028 | Screening time check in `onboarding` and `provisioning`; comparison of terms digests |
| FR-029 | Pure rule evaluation in the `risk` domain; inputs and rule version stored in `decision_input` |
| FR-030 | `risk` reads details by check ID from `ekyc`, `screening` and `identity` |
| FR-031 | Rules treat a missing input as review, never as approval |
| FR-032, FR-033 | `review_case` ordering, unique open assignment, constraint that two people differ |
| FR-034 | Masked responses, separate opening request with grant and audit entry |
| FR-035 | Three checks at the start of `provisioning` |
| FR-036 | Application ID as external reference; lookup before each new creation |
| FR-037 | `provisioning_attempt` counts to 5, then `provisioning.attempts-exhausted.v1` |
| FR-038 | Receipt resource, 5-minute timer row in `notification`, then SMS; email for a terminal status |
| FR-039 | Templates accept only an allow-list of fields; no service consumes a message failure |
| FR-040 | `ekyc` computes age and citizenship from chip data for the day of submission in the Vietnam time zone; a `risk` rule rejects |
| FR-041 | `policy_version` with approver and time; startup refuses a version without them |
| NFR-001 | SMS and all provider calls leave the request path of a step |
| NFR-002 | SLO of 99.5% per service (DEC-013 K38) |
| NFR-003 | Relay and consumers react within 2 seconds; the budget is in Risks and Trade-offs |
| NFR-004 | 1,000 applications an hour are about 17 a minute; 3 partitions per topic leave room to add consumers |
| NFR-005 | Unique `provisioning_request`, lookup by reference, and the reference is unique in the core banking system |
| NFR-006 | Timer job every 10 seconds with claimed rows, on every instance |
| NFR-007 | Audit entry in the same transaction as its cause ([SAD-003](SAD-003-data-platform.md#audit-log)) |
| NFR-008 | References only in events; log and metric fields from allow-lists; a test searches for the test identities |
| NFR-009 | Queue ordered by age and risk; metric of the oldest open case with an alert at 4 working hours |

## Risks and Trade-offs

| Topic | Consequence | Handling |
| --- | --- | --- |
| 60 seconds to a decision | The total limits of the provider calls add up: 12 s for the chip, up to 3 vendor calls of 22 s, then 10 s for screening. One slow provider alone breaks the target | The target covers 90% of applications. Measure each step, and run independent vendor calls in parallel |
| Ten services for one flow | More contracts, containers and partial failures than one application would have | Decided by the diagram behind DEC-016; the build order above adds them step by step |
| Reading by reference | A capability check fails when `application` or `document` is down | The command stays open and is sent again; no copy of personal data is needed |
| Step token valid for 5 minutes | A revoked device can act until expiry | Short lifetime; `identity` refuses new tokens at once |
| Keycloak is needed by every call between services | One stopped component stops all onboarding steps within 5 minutes and counts against the 99.5% of NFR-002 | Tokens in memory; health check, restart policy and an alert. The local stack runs one instance; a hosted environment needs at least two |
| A stolen service token | Its holder can call one service in the name of another until it expires | One audience, 5 minutes, TLS, and no token in a log |
| Start on another device | The holder of a taken-over phone number can cancel an open application, but sees no data | The owner is notified; the new application needs the owner's chip card and face |
| Own workflow engine | Timers, versions and retries are code of this repository | Pure domain table, restart tests and one replay test per version |

## Open Questions

None.
