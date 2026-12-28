---
id: PRD-002
title: Integration Adapters
service: integration
status: approved
owner: Repository owner
reviewers:
  - Repository owner (security review)
approvers:
  - Repository owner
approved_at: 2026-12-28
target_release: 0.1.0
security_impact: true
data_classification: restricted
capabilities:
  - audit-logging
  - idempotency
audit:
  storage: database-and-ecs
  retention_days: 1827
  store_rate_limited: true
external_side_effects:
  - name: National ID check
    protocol: http
    on_failure: compensate-503
  - name: eKYC vendor check
    protocol: http
    on_failure: compensate-503
  - name: Watchlist search
    protocol: http
    on_failure: compensate-503
  - name: Telco SIM owner check and SMS
    protocol: http
    on_failure: compensate-503
  - name: Push message
    protocol: http
    on_failure: compensate-503
  - name: Email message
    protocol: smtp
    on_failure: compensate-503
  - name: Core banking customer and account creation
    protocol: http
    on_failure: compensate-503
  - name: E-signature request
    protocol: http
    on_failure: compensate-503
  - name: Provider callback results
    protocol: kafka
    on_failure: transactional-outbox
related_decisions:
  - DEC-008
  - DEC-010
  - DEC-013
  - DEC-016
  - DEC-017
tags:
  - onboarding
  - integration
  - resilience
---

# PRD-002: Integration Adapters

## Overview

The integration adapters connect the [onboarding core](PRD-001-onboarding-core.md) to eight outside
systems. Each adapter hides one provider behind a contract that the bank owns, limits how long and
how often the provider is called, and can fail or be replaced on its own.

All adapters run in one `integration` service and are isolated from each other
([DEC-016](../../knowledge/decisions/DEC-016-onboarding-service-architecture.md) Q3). Release 0.1.0 is
for learning: it runs in the local stack, and no provider receives real customer data.

```mermaid
flowchart LR
  subgraph core["Onboarding core"]
    EK["ekyc"]
    SC["screening"]
    ID["identity"]
    NO["notification"]
    PR["provisioning"]
    DO["document"]
  end
  subgraph integration["integration: own limits per adapter"]
    A1["national-id"]
    A2["ekyc-vendor"]
    A3["watchlist"]
    A4["telco"]
    A5["core-banking"]
    A6["e-signature"]
    A7["push"]
    A8["email"]
  end
  EK --> A1
  EK --> A2
  SC --> A3
  SC --> A5
  ID --> A4
  NO --> A4
  NO --> A7
  NO --> A8
  PR --> A5
  DO --> A6
  A1 -.-> P1["National ID, VNeID"]
  A2 -.-> P2["eKYC vendor"]
  A3 -.-> P3["AML data provider"]
  A4 -.-> P4["Telco"]
  A5 -.-> P5["Core banking"]
  A6 -.-> P6["CA provider"]
  A7 -.-> P7["Push service"]
  A8 -.-> P8["SMTP server"]
```

### Adapters and limits

The total limit covers every attempt and the waiting time between them. "Safe to repeat" says
whether the adapter MAY send the request again when it does not know the outcome.

| Adapter | Operation | Caller | Safe to repeat | Limit per attempt | Attempts | Total limit |
| --- | --- | --- | --- | --- | --- | --- |
| `national-id` | Verify chip data, read VNeID data | `ekyc` | Yes | 5 s | 3 | 12 s |
| `ekyc-vendor` | Extract text, match faces, detect presentation attacks | `ekyc` | Yes | 10 s | 2 | 22 s |
| `watchlist` | Search sanctions and politically exposed person data | `screening` | Yes | 3 s | 3 | 10 s |
| `telco` | Check SIM owner | `identity` | Yes | 3 s | 3 | 10 s |
| `telco` | Send SMS | `identity`, `notification` | No | 5 s | 1 | 5 s |
| `push` | Send push message | `notification` | Yes, with the same message reference | 3 s | 3 | 10 s |
| `email` | Send email | `notification` | No | 10 s | 1 | 10 s |
| `core-banking` | Find customer, find by reference | `screening`, `provisioning` | Yes | 3 s | 3 | 10 s |
| `core-banking` | Create or close a customer record or account | `provisioning` | No | 15 s | 1 | 15 s |
| `e-signature` | Start signing, get evidence | `document` | Only with a provider idempotency key | 10 s | 1 | 10 s |

Retries over minutes and hours belong to the orchestrator (PRD-001, FR-006), not to the adapters.

### Providers in release 0.1.0

Every adapter also has a simulated provider for automated and load tests.

| Adapter | Provider | Limits to know |
| --- | --- | --- |
| `national-id` | Simulated | No access to VNeID or the national population database |
| `ekyc-vendor` | VNPT eKYC | The free plan is listed as 30 days and 100 requests |
| `watchlist` | OpenSanctions yente, run locally | The data is free for non-commercial use only |
| `telco` | Simulated, modeled on the CAMARA KYC Match API | No free test system was found for Vietnam |
| `core-banking` | Apache Fineract, run locally | Lookup of an account by external reference is not confirmed |
| `e-signature` | EU Digital Signature Service, run locally | Test certificate; the signatures have no legal value |
| `push` | Firebase Cloud Messaging | Reports acceptance, not delivery to the device |
| `email` | Mailpit in the local stack | Keeps every email on the local machine |

### Results

Every operation returns one of these outcomes, whatever the provider sends.

| Outcome | Meaning | HTTP |
| --- | --- | --- |
| `SUCCEEDED` | The provider completed the operation | 200 |
| `DECLINED` | The provider answered with a business refusal | 200 |
| `INVALID_REQUEST` | The request breaks the contract | 422 |
| `UNAVAILABLE` | Nothing happened at the provider; the caller MAY repeat later | 503 with `Retry-After` |
| `OUTCOME_UNKNOWN` | The provider may have acted; the caller MUST look up the reference first | 504 |

## Problem Statement

Each provider has its own protocol, error codes, limits and outages. If core services call providers
directly, a slow provider uses up their threads, a blind retry can create a second customer record,
and changing a vendor means changing business code. A call that times out is the most dangerous case,
because the provider may already have acted.

## Goals

- Contain the failure of one provider to the steps that need it.
- Tell callers whether an operation happened, did not happen, or has an unknown outcome.
- Replace a provider without changing a core service.
- Send each provider only the data that its operation needs.

## Non-Goals

- Business decisions, such as whether a match score is high enough.
- Retries longer than one request, and the state of an application.
- Storing images, chip data or raw provider responses.
- Contracts and service levels with vendors for a launch to real customers.

## Functional Requirements

### Common behavior

- **FR-001**: `integration` MUST offer one contract per capability with the bank's own terms, and MUST NOT expose a provider's field names, codes or messages.
- **FR-002**: Each adapter MUST have its own connection pool, concurrency limit, circuit breaker, credentials and feature flag. A full or open adapter MUST NOT delay another one.
- **FR-003**: Each operation MUST stop at its total limit. The order MUST be concurrency limit, total limit, retry, circuit breaker, attempt limit, provider call, so that the breaker counts each attempt.
- **FR-004**: An adapter MUST retry only a connection failure, a timeout or HTTP 429, 502, 503 or 504, and only for an operation that is safe to repeat. It MUST use exponential backoff with jitter and MUST respect `Retry-After` within the total limit.
- **FR-005**: An adapter MUST return `OUTCOME_UNKNOWN` when a request that is not safe to repeat was sent and no definite answer arrived. It MUST NOT send that request again.
- **FR-006**: A circuit breaker MUST open when 50% of at least 20 calls in 60 seconds fail or exceed the attempt limit. It MUST stay open for 30 seconds and close after 5 successful trial calls.
- **FR-007**: An adapter MUST return `UNAVAILABLE` when its breaker is open, its concurrency limit is reached or its feature flag is off. It MUST NOT return a default, cached or assumed check result.
- **FR-008**: Each adapter MUST keep within the provider's agreed request rate, and each attempt MUST count toward it.
- **FR-009**: `integration` MUST accept a call only from the services listed for that operation and MUST return HTTP 403 to any other.
- **FR-010**: `integration` MUST send a provider only the fields on that operation's allow-list, and MUST NOT store images, chip data or raw provider payloads.
- **FR-011**: `integration` MUST write an audit entry for each provider call with the application ID, provider, operation, provider reference, outcome, duration and attempt count.
- **FR-012**: Provider credentials MUST come from the secret store, MUST be separate for each adapter, and MUST be replaceable while the old and new credentials are both valid, without failed calls.

### Provider operations

- **FR-013**: `national-id` MUST return whether the chip data is authentic, with the check method and time. VNeID data MUST be requested only with recorded consent.
- **FR-014**: `ekyc-vendor` MUST read images from `document` with a single-use grant, stream them to the vendor, and return scores with the vendor's model version.
- **FR-015**: `watchlist` MUST return each possible match with its list, list version and match score, and MUST return `UNAVAILABLE` when the list data is older than 24 hours.
- **FR-016**: `telco` MUST return match, mismatch or not available for the SIM owner, without returning the owner's data, and MUST send SMS with the caller's message reference.
- **FR-017**: `core-banking` MUST put the application ID in every creation request and MUST offer a lookup of the customer record and of the account by that reference. Where the provider cannot find an account by reference, the adapter MUST find the customer record first and compare the reference of each of its accounts.
- **FR-018**: `e-signature` MUST send only the digest of the terms where the provider supports it, and MUST return the signature, the certificate chain and the signing time.
- **FR-024**: `push` MUST send the caller's message reference with each message so that the app can ignore a repeated one. `SUCCEEDED` MUST mean only that the provider accepted the message; the app confirms receipt to `notification`.
- **FR-025**: `email` MUST send each message with the caller's message reference, and MUST limit the SMTP connection to 5 seconds within the attempt limit.

### Callbacks and replacement

- **FR-019**: `integration` MUST accept a provider callback only with a valid signature and a timestamp at most 5 minutes old. It MUST store the callback before it confirms receipt, and MUST ignore a repeated one.
- **FR-020**: `integration` MUST publish each accepted callback as `integration.<capability>-completed.v1` through the outbox.
- **FR-021**: The provider of each adapter MUST be a configuration choice. An operation that waits for a callback MUST finish with the provider that started it.
- **FR-022**: Every provider implementation MUST pass the same contract tests for its capability, including slow, failing, malformed and duplicate responses.
- **FR-023**: Simulated providers MUST run as separate programs in local and test environments. The released image MUST NOT contain them.

## Non-Functional Requirements

- **NFR-001**: `integration` MUST add at most 50 ms at p95 to the provider's own response time.
- **NFR-002**: With one provider stopped or answering after 60 seconds, the p95 of every other adapter MUST rise by at most 10%, and their added error rate MUST be 0%.
- **NFR-003**: At least 99.5% of requests MUST complete without a server error caused by `integration` over 30 days. Provider failures are measured separately for each provider.
- **NFR-004**: Each adapter MUST handle 20 calls per second, and `ekyc-vendor` MUST handle 5 checks per second with images of up to 10 MB.
- **NFR-005**: No operation MUST run longer than its total limit plus 500 ms.
- **NFR-006**: Changing to a provider that is already implemented MUST take at most 15 minutes and 0 code changes in the onboarding core.
- **NFR-007**: Provider connections MUST use TLS 1.2 or later with certificate checks, and 0 identity numbers, images or credentials MUST appear in logs or traces.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-022): The same contract tests pass against 2 implementations of a capability, and no response contains a provider code.
- **AC-002** (Refs: FR-002, NFR-002): With the `ekyc-vendor` provider answering after 60 seconds under full load, the other seven adapters stay within their targets.
- **AC-003** (Refs: FR-003, FR-004, NFR-005): A `watchlist` provider that always times out receives at most 3 attempts, and the caller gets a response within 10.5 seconds.
- **AC-004** (Refs: FR-005, FR-017): The core banking system creates a customer record and drops the connection. The caller gets `OUTCOME_UNKNOWN`, the provider received 1 creation request, and the lookup by application ID finds the record. The same test for an account creation finds the account.
- **AC-005** (Refs: FR-006, FR-007): After 10 failures in 20 calls the breaker opens, calls return HTTP 503 with `Retry-After` without reaching the provider, and the adapter recovers after 5 successful trial calls.
- **AC-006** (Refs: FR-008): Load above the agreed rate, retries included, never exceeds that rate at the provider.
- **AC-007** (Refs: FR-009): `screening` gets HTTP 403 when it calls account creation.
- **AC-008** (Refs: FR-010, FR-011, NFR-007): After a complete eKYC check, a search of the database and logs finds no image, identity number or raw payload, and the audit log has 1 entry for each provider call.
- **AC-009** (Refs: FR-012): Credentials are replaced during continuous calls without a failed call.
- **AC-010** (Refs: FR-013): Changed chip data returns `DECLINED`, and a VNeID request without consent returns HTTP 422.
- **AC-011** (Refs: FR-014): The vendor receives the image that `document` stored, proven by its digest, and a second use of the grant fails.
- **AC-012** (Refs: FR-015): List data that is 25 hours old returns `UNAVAILABLE` instead of an empty match list.
- **AC-013** (Refs: FR-016): A SIM owner check returns no name or identity number, and a failed SMS is sent 1 time.
- **AC-014** (Refs: FR-018): The returned signature verifies against the digest of the terms and the certificate chain.
- **AC-015** (Refs: FR-019, FR-020): A callback with a wrong signature or a 6-minute-old timestamp is refused, and a repeated valid one publishes 1 event.
- **AC-016** (Refs: FR-021, NFR-006): Changing the e-signature provider while a signing is open completes that signing with the old provider and starts the next with the new one, without a release of the onboarding core.
- **AC-017** (Refs: FR-023): The released image contains no simulator class or endpoint.
- **AC-018** (Refs: NFR-001, NFR-003, NFR-004): A load test with simulated providers meets the added time, error and throughput targets.
- **AC-019** (Refs: FR-024): A push provider that times out once receives the same message reference twice, and the outcome is `SUCCEEDED` without a claim of delivery.
- **AC-020** (Refs: FR-025): An SMTP server that drops the connection after the message was sent receives 1 message, and the caller gets `OUTCOME_UNKNOWN`.

```gherkin
Feature: Integration adapters

  Scenario: An unknown outcome is not repeated
    Given the core banking provider accepts a customer creation and drops the connection
    When provisioning requests the customer creation
    Then the outcome is "OUTCOME_UNKNOWN"
    And the provider received 1 creation request

  Scenario: An open breaker does not produce a check result
    Given the circuit breaker of the "watchlist" adapter is open
    When screening requests a watchlist search
    Then the response status is 503
    And the response contains no match result
```

## Rollout and Metrics

Each adapter has its own feature flag, default off:

- `integration.features.national-id-enabled`
- `integration.features.ekyc-vendor-enabled`
- `integration.features.watchlist-enabled`
- `integration.features.telco-enabled`
- `integration.features.core-banking-enabled`
- `integration.features.e-signature-enabled`
- `integration.features.push-enabled`
- `integration.features.email-enabled`

In release 0.1.0, enable each adapter in the local stack, first with its simulated provider. Before
the flag is turned on with a provider from the table above, that provider MUST pass the contract
tests of FR-022, and its limits MUST be compared with the limits in this document. For
`core-banking`, the lost-response test of AC-004 MUST also pass against Fineract. A launch to real
customers needs the conditions in [PRD-001](PRD-001-onboarding-core.md#rollout-and-metrics) and a new
choice of providers.

Turning a flag off is the rollback: callers get `UNAVAILABLE`, and the
orchestrator keeps the applications waiting. Turn off an adapter when it returns a wrong result, or
when `OUTCOME_UNKNOWN` exceeds 1% of its creation requests in one hour.

Track these metrics by adapter, operation and provider:

- `kbi.integration.calls.total`, by outcome, and `kbi.integration.calls.duration`;
- `kbi.integration.breaker.state` and `kbi.integration.permits.used`;
- `kbi.integration.outcomes.unknown`, which alerts at the first core banking creation;
- `kbi.integration.callbacks.rejected`, by reason.

## Open Questions

None.
