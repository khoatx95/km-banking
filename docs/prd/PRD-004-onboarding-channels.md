---
id: PRD-004
title: Onboarding Channels
service: bff
status: approved
owner: Repository owner
reviewers:
  - Repository owner (security review)
approvers:
  - Repository owner
approved_at: 2026-12-30
target_release: 0.2.0
security_impact: true
data_classification: restricted
capabilities:
  - idempotency
  - rate-limiting
rate_limit:
  requests_per_minute: 100
  key: client-ip
  scope: per-instance
  proxy_trust: none
related_decisions:
  - DEC-016
  - DEC-019
  - DEC-022
  - DEC-025
  - DEC-027
  - DEC-028
  - DEC-032
  - DEC-038
tags:
  - onboarding
  - channels
---

# PRD-004: Onboarding Channels

## Overview

This document adds the parts through which people reach the onboarding core: a gateway, a backend for
the mobile app (`bff`) and a console for bank staff (`console`). With them, one application goes from a
phone number to an open account without a request made by hand.

[PRD-001](PRD-001-onboarding-core.md) left these three parts out. The mobile app stays out here too: a
test client plays it. Release 0.2.0 is for learning. It runs only in the local stack, with synthetic
data, and its numeric targets are assumptions that load tests check.

```mermaid
flowchart LR
  APP["Test client in place of the app"] --> GW["gateway"]
  STAFF["Staff browser"] --> GW
  GW --> BFF["bff"]
  GW --> CON["console"]
  BFF --> CORE["onboarding, identity, document, notification"]
  CON --> STAFFAPI["review, onboarding, audit, screening"]
```

## Problem Statement

The twelve services exist, but nothing outside the internal network can call them. No onboarding
journey has run from end to end: a reviewer decides a case with hand-written requests, and nothing
limits how often one address asks for a one-time password.

The customer also never accepts the terms. `onboarding` asks for the signature as soon as an
application is approved, and no operation shows the customer the text. PRD-001 FR-022 requires the
signature of the terms that the customer saw.

Auditors and compliance staff also send requests by hand. `audit` shows a legal hold request only to a
person who has its ID, and `screening` cannot show a proposed blocklist, so the second person cannot
find what waits for them.

## Goals

- Run one application from the first screen to the open account through public entry points only.
- Let a customer read the terms and accept them before they are signed.
- Let staff decide review cases and recover stopped applications in a browser.
- Let auditors search the audit log, and compliance staff manage legal holds and the blocklist, in a browser.
- Keep every service of the core unreachable from outside the internal network.

## Non-Goals

- Mobile screens, the eKYC SDK and device integrity checks in an app.
- Export of audit search results.
- Staff account management, which stays in the identity provider.
- A hosted environment, a public domain name and a web application firewall.
- A second language and the wording of the bank's legal texts.

## Functional Requirements

### Gateway

- **FR-001**: The gateway MUST be the only entry from outside the internal network and MUST route only to `bff` and `console`. No operation of another service MUST be reachable through it.
- **FR-002**: The gateway MUST remove forwarding headers that a caller sends and MUST set them itself.
- **FR-003**: The gateway MUST answer HTTP 429 with `Retry-After` when one client address sends more than 100 requests in 1 minute, or asks for more than 10 one-time passwords in 60 minutes.

### App backend

- **FR-004**: `bff` MUST offer the app one API for the whole journey: phone verification, application start, device challenge and step token, consent, customer data, passkey, file upload, submission, status, cancellation, push target and push receipt.
- **FR-005**: `bff` MUST use its own service token only for phone verification, application start, device challenge and step token. Every other request MUST carry the step token of the customer to the service that owns the step.
- **FR-006**: `bff` MUST pass the `Idempotency-Key` of the app unchanged and MUST NOT repeat a step by itself.
- **FR-007**: `bff` MUST pass an uploaded file to `document` as it arrives and MUST NOT store it.
- **FR-008**: `bff` MUST return the current consent texts and terms, each with its version and SHA-256 digest. The digest of the terms MUST be the one that `onboarding` sends for signing.
- **FR-009**: `bff` MUST return only the neutral status, next action and reason codes of `onboarding`, and errors without internal details.

### Acceptance of the terms

- **FR-010**: `onboarding` MUST NOT ask for a signature until the customer has accepted, with the step token, the version and digest of the current terms. It MUST record the version, digest and time of the acceptance in the same transaction as its audit entry.
- **FR-011**: While the acceptance is missing, the status MUST stay `SIGNING_PENDING` with the next action `SIGN_TERMS`, and after it the next action MUST be `WAIT`. The 7-day signing limit MUST apply as before.
- **FR-012**: An application that started before the acceptance step exists MUST finish on its earlier workflow version.

### Staff console

- **FR-013**: `console` MUST authenticate staff through OpenID Connect with the authorization code flow and PKCE, and MUST refuse a session without a second factor. A session MUST end after 15 minutes without activity.
- **FR-014**: `console` MUST show each person only the actions of their role. The called service MUST still check the role of every request.
- **FR-015**: A reviewer MUST be able to see the waiting cases in the order of `review`, with due time and late cases marked, and to take and release a case.
- **FR-016**: `console` MUST show the findings of a case with the identity number masked, and MUST open the number or a file only on a separate action of the reviewer who holds the case.
- **FR-017**: A reviewer MUST be able to propose an outcome with a reason from the list of `review`, and another reviewer to confirm it or send the case back.
- **FR-018**: An operator MUST be able to list the applications in `MANUAL_RECOVERY` and to retry or abandon one. Abandoning MUST ask for confirmation first. `onboarding` MUST offer the list to the operator role only, without customer data.

### Journey

- **FR-019**: A test client MUST play the app through the gateway: it holds a device key, signs challenges, registers a passkey with a software authenticator, uploads synthetic captures, accepts the terms and confirms push receipts. It MUST refuse to run against anything but the local stack.

### Audit log, legal holds and blocklist

- **FR-020**: An auditor MUST be able to search the audit log by application, actor, action and time in `console`, page by page.
- **FR-021**: A compliance person MUST be able to ask in `console` to place or lift a legal hold with a reason code and a case reference, and another compliance person to confirm it.
- **FR-022**: `audit` MUST list the legal hold requests by status, page by page, to the auditor and compliance roles, and `console` MUST show the list. An auditor MUST NOT be able to ask for or confirm a hold.
- **FR-023**: A compliance person MUST be able to propose a whole blocklist in `console` from a file of at most 50,000 identity numbers, and another compliance person to approve it by uploading their own copy of the list.
- **FR-024**: `screening` MUST list the imports that wait for approval to the compliance role, each with its proposer, time, number of entries, and the counts of entries added and removed against the list in force. It MUST NOT return an identity number.
- **FR-025**: `console` MUST pass the blocklist file of the proposer and of the approver to `screening` without storing it, and MUST NOT show its numbers again.
- **FR-026**: `screening` MUST put a proposed blocklist in force only when the approver's copy holds the same identity numbers, in any order. Otherwise it MUST answer HTTP 409 without naming a number, and MUST keep the list in force and the proposal unchanged. It MUST compare keyed hashes and MUST NOT store the copy.

## Non-Functional Requirements

- **NFR-001**: Step requests MUST respond through the gateway within 500 ms at p95 with 50 requests per second, excluding file uploads, and the gateway and `bff` together MUST add at most 50 ms of that.
- **NFR-002**: At least 99.5% of requests to the gateway, `bff` and `console` MUST complete without a server error over 30 days.
- **NFR-003**: The case queue MUST show within 2 seconds at p95 with 1,000 waiting cases.
- **NFR-004**: Logs, traces and metrics of the three parts MUST contain 0 identity numbers, names, images, one-time passwords or tokens.
- **NFR-005**: The gateway and `bff` MUST keep 0 customer records and files at rest, and a staff browser MUST keep 0 identity numbers or images after the session ends.
- **NFR-006**: 100% of connections into and between the three parts and the services MUST use TLS 1.2 or later.
- **NFR-007**: The first page of an audit search for one application and each waiting list of FR-022 and FR-024 MUST show within 2 seconds at p95.

## Acceptance Criteria

- **AC-001** (Refs: FR-004, FR-019, NFR-006): The test client opens an account through the gateway, from the phone number to `COMPLETED`, with no other request made by hand.
- **AC-002** (Refs: FR-015, FR-017, FR-019): An application that needs review reaches `COMPLETED` after two reviewers decide it in the console.
- **AC-003** (Refs: FR-001): A request from outside to any service of the core, to a health or metrics path, or to a dead-letter replay is refused.
- **AC-004** (Refs: FR-002, FR-003): The 101st request of one address in a minute and the 11th one-time password in an hour get HTTP 429, also when the caller sends a forwarding header with another address.
- **AC-005** (Refs: FR-005): A request without a step token for a customer step gets HTTP 401, and a step token of another application gets HTTP 404.
- **AC-006** (Refs: FR-006): A repeated step with the same key returns the first response, and one request of the app causes one request to the owning service.
- **AC-007** (Refs: FR-007, NFR-005): After an upload of 10 MB, neither the gateway nor `bff` has a copy of the file on disk.
- **AC-008** (Refs: FR-008, FR-010): The digest of the signed file equals the digest of the text that `bff` returned and the client accepted. An acceptance with another digest is refused with HTTP 409.
- **AC-009** (Refs: FR-010, FR-011): An approved application without acceptance has no signing request after 1 hour, and expires after 7 days.
- **AC-010** (Refs: FR-012): An application that waits for a signature when the step is added completes without an acceptance.
- **AC-011** (Refs: FR-009): A possible sanctions match shows the app the same status, next action and reason code as another case in review.
- **AC-012** (Refs: FR-013): A person without a second factor cannot use the console, and a session left for 16 minutes asks for authentication again.
- **AC-013** (Refs: FR-014): A reviewer sees no retry action, and a retry request with the reviewer's token gets HTTP 403.
- **AC-014** (Refs: FR-016, NFR-005): Opening the identity number writes one audit entry, and after the session ends the browser storage and cache hold neither the number nor a file.
- **AC-015** (Refs: FR-018): An operator finds a stopped application in the list and abandons it after a confirmation. The list holds no name, number or contact.
- **AC-016** (Refs: NFR-001, NFR-002, NFR-003): A load test with 1,000 applications in one hour and 1,000 waiting cases meets the response and error targets.
- **AC-017** (Refs: NFR-004): After the journeys of AC-001 and AC-002, a search of logs, traces and metrics finds none of the test identity data, codes or tokens.
- **AC-018** (Refs: FR-020, NFR-007): An auditor finds the entries of one application in the console within the target, and the search has its own audit entry. A reviewer sees no search screen, and a search with the reviewer's token gets HTTP 403.
- **AC-019** (Refs: FR-021, FR-022): A second compliance person finds a hold request in the waiting list and confirms it, and confirming the own request gets HTTP 403. An auditor sees the request, and a confirmation with the auditor's token gets HTTP 403.
- **AC-020** (Refs: FR-023, FR-024): A second compliance person sees the counts of a proposed list of 50,000 numbers and approves it with their own copy, and approving the own proposal gets HTTP 403.
- **AC-021** (Refs: FR-025, NFR-004, NFR-005): After the uploads of the proposer and the approver, the numbers are in no file or log of the console and not in the browser storage or cache.
- **AC-022** (Refs: FR-026): A copy with the same count but one other number gets HTTP 409, the answer holds no number, and the earlier list stays in force. The proposal can still be approved with a copy that matches.

```gherkin
Feature: Onboarding through the public entry points

  Scenario: The customer accepts the terms
    Given an approved application with the next action "SIGN_TERMS"
    And the app shows the terms that "bff" returned
    When the customer accepts that version and digest
    Then the next action is "WAIT"
    And the signed file has the same digest

  Scenario: Nothing is signed without acceptance
    Given an approved application
    When the customer does not accept the terms
    Then no signature is requested
    And the application status remains "SIGNING_PENDING"
```

## Rollout and Metrics

The journey through `bff` is controlled by the `bff.features.journey-enabled` feature flag, default
off. Release 0.2.0 turns it on only in the local stack. Turn the flag off as the rollback when the
server error rate exceeds 0.5% for 5 minutes. Applications already started keep their state.

The acceptance step arrives as a new workflow version of `onboarding`, so open applications finish as
they started.

The audit search of the console needs the search flag of [PRD-003](PRD-003-data-platform.md), which
release 0.2.0 turns on in the local stack.

Track these metrics without personal data in labels:

- `kbi.bff.requests`, by operation and status class;
- `kbi.bff.duration`, by operation;
- `kbi.bff.rejections`, by reason.

## Open Questions

None.
