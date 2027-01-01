---
id: SAD-002
title: Integration Adapters Architecture
prd: PRD-002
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
  - DEC-008
  - DEC-010
  - DEC-013
  - DEC-016
  - DEC-017
  - DEC-018
  - DEC-019
tags:
  - onboarding
  - integration
  - resilience
---

# SAD-002: Integration Adapters Architecture

## Overview

This document describes how the `integration` service meets
[PRD-002](../prd/PRD-002-integration-adapters.md). It is an anti-corruption layer: the onboarding core
speaks the bank's terms, and only this service knows a provider.

The service is one deployment with eight adapters. Each adapter has its own limits, so that a stopped
provider uses up only its own share of the service.

```mermaid
flowchart TB
  CALLER["Core service"] --> API["adapter.in.web: one contract per capability"]
  API --> UC["application.service: allow-list, outcome, audit"]
  UC --> PORT["application.port.out: one port per capability"]
  subgraph lane["One lane per adapter operation"]
    PORT --> BH["Concurrency limit"]
    BH --> TL["Total limit"]
    TL --> RT["Retry"]
    RT --> RL["Request rate"]
    RL --> CB["Circuit breaker"]
    CB --> AL["Attempt limit"]
    AL --> CL["Provider client"]
  end
  CL -.-> PROV["Provider or simulator"]
  PROV -.->|"callback"| CBK["adapter.in.web: callbacks"]
  CBK --> OUT["Outbox, then Kafka"]
```

## Constraints

| Constraint | Source |
| --- | --- |
| One `integration` service with isolated adapters | [DEC-016](../../knowledge/decisions/DEC-016-onboarding-service-architecture.md) Q3 |
| Operations, limits, attempts and outcomes as listed in the PRD | [PRD-002](../prd/PRD-002-integration-adapters.md#adapters-and-limits) |
| Providers of release 0.1.0 as listed in the PRD; no real customer data | DEC-016, [DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md) |
| Resilience4j is the approved library; a new Maven group needs approval | [DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K7, K23 |
| Callers prove who they are with a Keycloak token | [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md) Q1 |
| Secrets come from the local key store as environment variables, never from a file | [Local delivery](../../deploy/local/README.md#secrets) |

## Building Blocks

| Part | Package | Responsibility |
| --- | --- | --- |
| Capability controllers | `adapter.in.web` | One controller per capability; maps the five outcomes to HTTP |
| Callback controllers | `adapter.in.web` | Verify, store and confirm provider callbacks |
| Capability services | `application.service` | Check the caller, choose the provider, record the call, return the outcome |
| Capability ports | `application.port.out` | One interface per capability, with the bank's terms |
| Provider clients | `adapter.out.client.<adapter>` | Protocol, field names and error codes of one provider; return an outcome |
| Lanes | `bootstrap` | Build the limits of each adapter operation from typed properties |
| Call store | `adapter.out.persistence` | Operations, callbacks, outbox and audit sequence |

A provider client cannot be called without its lane: `bootstrap` registers only the wrapped port as a bean.
An architecture test checks that no client package depends on another one.

### Lane settings

Limits per attempt, attempts and total limits are those of the PRD. These values are added here. They are
starting points that the load test checks.

| Adapter operation | Concurrency limit | Reason |
| --- | --- | --- |
| `national-id` | 40 | 20 calls a second at an assumed 2 s |
| `ekyc-vendor` | 60 | 5 checks a second with up to 3 calls at an assumed 4 s |
| `watchlist`, `telco` SIM owner, `core-banking` find, `push` | 30 each | 20 calls a second at an assumed 1.5 s |
| `telco` SMS, `email`, `e-signature` | 40 each | 20 calls a second at an assumed 2 s |
| `core-banking` create and close | 40 | 20 calls a second at an assumed 2 s |

A full lane answers `UNAVAILABLE` at once and has no queue, because a queue would hide the overload and use up
the total limit. Requests run on virtual threads, so a waiting call holds no platform thread that another
adapter needs. Each lane also has its own HTTP connection pool with the size of its concurrency limit.

### Details that the library does not give

- **Closing the breaker.** Resilience4j closes a half-open breaker when the failure rate of the trial calls is below
  the threshold. With 5 trial calls and 50%, 2 failures would still close it. The PRD asks for 5 successful
  calls, so a listener opens the breaker again at the first failed trial call.
- **Request rate.** The PRD order does not name the rate limit. It sits inside the retry, so that every
  attempt counts, and outside the breaker, so that a refused permit is not a provider failure.
- **Counting.** `DECLINED` and `INVALID_REQUEST` are answers of a healthy provider and do not count as breaker
  failures.

## Contracts

### REST operations

Every operation is a `POST` with the application ID, the caller's reference and only the fields of its
allow-list. The response has the outcome, the provider reference, the time and the capability's own result.

| Capability | Allowed callers | `x-idempotency` |
| --- | --- | --- |
| Verify chip, read VNeID data | `ekyc` | Safe to repeat |
| Extract text, match faces, detect presentation attacks | `ekyc` | Safe to repeat |
| Search watchlists | `screening` | Safe to repeat |
| Check SIM owner | `identity` | Safe to repeat |
| Send SMS | `identity`, `notification` | By the caller's message reference |
| Send push message | `notification` | By the caller's message reference |
| Send email | `notification` | By the caller's message reference |
| Find customer | `screening`, `provisioning` | Safe to repeat |
| Find by reference | `provisioning` | Safe to repeat |
| Create or close customer record and account | `provisioning` | By application ID and operation |
| Start signing, get evidence | `document` | By the caller's signing reference |

For an operation that is not safe to repeat at the provider, `integration` stores the reference before the
call. A second request with the same reference gets the stored outcome and does not reach the provider.
A caller that wants a new SMS or a new creation attempt uses a new attempt number in its reference.

### Events

`integration.<capability>-completed.v1` carries the operation ID, the application ID, the outcome and neutral
reason codes. `document` consumes the one for signing. Details are read from the REST contract.

## Data

| Table | Content | Personal data |
| --- | --- | --- |
| `provider_operation` | Operation ID, application ID, capability, provider, caller reference, state, outcome, provider reference, times, attempts | None |
| `provider_callback` | Provider, callback ID (unique together), operation ID, received time, normalized outcome | None |
| Outbox, audit sequence | As in [SAD-003](SAD-003-data-platform.md#data) | None |

Request and response bodies exist only in memory. An image is streamed from `document` to the vendor and never
held as a whole. Provider error texts are mapped to a code in the client; the original text is dropped, because it can
repeat the request.

## Runtime View

### Unknown outcomes

```mermaid
sequenceDiagram
  participant P as provisioning
  participant I as integration
  participant C as Core banking
  P->>I: create customer, application ID
  I->>I: store operation as STARTED
  I->>C: create, external reference = application ID
  C--xI: connection lost
  I->>I: store OUTCOME_UNKNOWN and audit entry
  I-->>P: 504 OUTCOME_UNKNOWN
  P->>I: find by reference
  I->>C: search by external reference
  C-->>I: customer found
  I-->>P: 200 SUCCEEDED with customer reference
  P->>P: continue with the account
```

An operation that is still `STARTED` after its total limit belongs to a process that stopped. A job sets it to
`OUTCOME_UNKNOWN` and writes its audit entry, so that no provider call stays without one.

When the lookup finds nothing, the creation may still be running at the provider. `provisioning` waits 60 seconds
after an unknown outcome before the lookup that permits a new creation. The unique external reference in the
core banking system is the last protection against two requests that overlap.

### Images for the vendor

`document` accepts a read grant once, and `ekyc-vendor` has 2 attempts. `ekyc` therefore requests one grant for each
file and attempt and passes them together. The total limit of 22 seconds is shorter than the 60 seconds of a
grant, and an unused grant expires.

### Callbacks

1. Verify the signature over the raw body with the provider's key, and the timestamp against 5 minutes.
2. Find the operation, and refuse a callback from a provider that did not start it.
3. Insert the callback and the outbox event in one transaction. A repeated callback breaks the unique key and is
   confirmed without a second event.
4. Confirm receipt after the commit.

`provider_operation` stores the provider that started an operation. A configuration change affects only new operations, and
the client of the former provider stays active until its last open operation ends.

## Security

- **Callers.** Every call needs a Keycloak token for the audience `integration`, checked as described in
  [SAD-001](SAD-001-onboarding-core.md#tokens-between-services). The client ID in it is compared with the allow-list of
  the operation before anything else happens. A missing or invalid token gets HTTP 401 and an unlisted service HTTP 403.
- **Credentials.** Each adapter has a current and a next credential slot. When a provider refuses the current
  one with HTTP 401, the lane uses the next one for the same request and raises a metric. This is safe for a
  creation too, because a refused request had no effect. Both slots are filled before the provider withdraws the
  old credential, so replacement needs no restart at that moment.
- **Outgoing data.** Each client builds its request from a type that has only the allow-listed fields. A contract test
  compares the sent body with the list.
- **Connections.** TLS 1.2 or later with certificate checks. Simulators and local providers use certificates of the
  local certificate authority, not a disabled check.
- **Callbacks.** They are the only inbound path for outside systems and have their own request limit. They carry the
  provider's signature in place of a Keycloak token, and no other endpoint accepts that signature.
- **Logs.** Clients log the operation ID, provider, outcome and duration. HTTP client body logging is off in every
  environment.

## Failure Handling

| Situation | Outcome for the caller | Counts for the breaker |
| --- | --- | --- |
| Connection refused, before anything was sent | `UNAVAILABLE` after the permitted attempts | Yes |
| Timeout or lost connection, safe to repeat | `UNAVAILABLE` after the permitted attempts | Yes |
| Timeout or lost connection, not safe to repeat | `OUTCOME_UNKNOWN`, 1 attempt | Yes |
| HTTP 429, 502, 503 or 504, safe to repeat | Retry within the total limit, then `UNAVAILABLE` | Yes |
| HTTP 502 or 504, not safe to repeat | `OUTCOME_UNKNOWN` | Yes |
| HTTP 429 or 503, not safe to repeat | `UNAVAILABLE` only if the provider documents that nothing happened, else `OUTCOME_UNKNOWN` | Yes |
| Business refusal | `DECLINED` | No |
| Answer that breaks the provider's contract | `UNAVAILABLE`, or `OUTCOME_UNKNOWN` when not safe to repeat | Yes |
| Breaker open, lane full, no rate permit, flag off | `UNAVAILABLE` with `Retry-After` | No |
| Watchlist data older than 24 hours | `UNAVAILABLE` | No |

No lane has a fallback value. Retries over minutes belong to the orchestrator
([SAD-001](SAD-001-onboarding-core.md#one-owner-for-retries)).

## Deployment

`integration` runs as one container with its own database. These programs run beside it in the local stack:

| Program | Used by | Note |
| --- | --- | --- |
| Provider simulators | All adapters in automated and load tests | Separate image and Compose profile; never part of the service image |
| Apache Fineract with its database | `core-banking` | External reference holds the application ID |
| OpenSanctions yente with its search index | `watchlist` | Needs a scheduled data refresh of less than 24 hours |
| EU Digital Signature Service | `e-signature` | Test certificate |
| Mailpit | `email` | Already in the stack |

VNPT eKYC and Firebase Cloud Messaging are outside the machine. Only test images and test devices may reach them.
Automated tests always use the simulators.

Choosing a provider is the property `integration.adapters.<adapter>.provider`. Changing it is a configuration
delivery without a new image.

## Requirement Coverage

| Requirement | How it is met |
| --- | --- |
| FR-001 | Capability ports and contracts; clients map every provider code |
| FR-002 | One lane, pool, breaker, credential pair and flag per adapter |
| FR-003 | Fixed wrapping order in `bootstrap`, with a test that reads the order |
| FR-004 | Retry predicate per operation from the table in Failure Handling |
| FR-005 | Stored `STARTED` operation and a lane with 1 attempt |
| FR-006 | 60-second window, 20 calls, 50%, 30 seconds open, and the listener for 5 successful trial calls |
| FR-007 | Refusals map to `UNAVAILABLE`; no lane has a fallback |
| FR-008 | Rate limit inside the retry |
| FR-009 | Allow-list per operation on the client ID of the verified token |
| FR-010 | Allow-listed request types; no body in the database |
| FR-011 | One audit entry per `provider_operation`, also for stopped processes |
| FR-012 | Current and next credential slot |
| FR-013 | `national-id` returns method and time; the request type requires a consent reference for VNeID data |
| FR-014 | One read grant per file and attempt, streamed; model version in the result |
| FR-015 | Match type with list, list version and score; age check of the index before each search |
| FR-016 | SIM owner result has three values and no owner field; SMS carries the caller's reference |
| FR-017 | External reference in both creations; lookup of the customer first, then a comparison of its accounts' references |
| FR-018 | Digest in the request type; evidence with signature, chain and time |
| FR-019, FR-020 | Callback steps 1 to 4 and the unique callback ID |
| FR-021 | Provider property; `provider_operation` keeps the starting provider |
| FR-022 | One abstract contract test per capability that every client and its simulator extend |
| FR-023 | Simulators in a separate image; an image test searches the service image for them |
| FR-024 | Message reference in the push payload; the contract defines `SUCCEEDED` as accepted |
| FR-025 | Message reference as header; SMTP connect limit of 5 seconds |
| NFR-001 | Overhead metric: total time minus provider time |
| NFR-002 | Separate lanes and pools, virtual threads; a load test with one stopped provider |
| NFR-003 | Own error rate without outcomes that a provider caused |
| NFR-004 | Lane settings above; images are streamed |
| NFR-005 | Total limit outside the retry; it interrupts the attempt |
| NFR-006 | Provider property and a delivery without a new image |
| NFR-007 | TLS settings per client; logs without bodies; a search for test identities |

## Risks and Trade-offs

| Topic | Consequence | Handling |
| --- | --- | --- |
| VNPT free plan of 100 requests | The orchestrator can send a command 29 times in a day, with 2 attempts each. One stuck application could use the plan alone | Keep the simulator as default. Set the vendor's request rate to a daily budget, and use the real vendor only for supervised tests |
| One service holds all provider credentials | A break-in exposes all of them | Accepted in DEC-016 Q3; separate credentials per adapter limit the damage at each provider |
| Lookup of a Fineract account by reference is not confirmed | A second account would be possible | Customer first, then its accounts (FR-017). The lost-response test gates the feature flag |
| Shared memory and CPU | A defect in one client can still stop all adapters | Lanes bound calls, not defects; memory limit and image streaming tests |
| Yente is unavailable while its index loads | Screening waits | `UNAVAILABLE` is the correct answer; the orchestrator keeps the application |

## Open Questions

None.
