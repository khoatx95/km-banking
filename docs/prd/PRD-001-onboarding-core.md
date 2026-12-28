---
id: PRD-001
title: Onboarding Core
service: onboarding
status: draft
owner: Repository owner
security_impact: true
data_classification: restricted
capabilities:
  - audit-logging
  - idempotency
audit:
  storage: database-and-ecs
  retention_days: 1827
  store_rate_limited: false
external_side_effects:
  - name: Commands, results and domain events
    protocol: kafka
    on_failure: transactional-outbox
state_machine:
  states:
    - { name: DRAFT, terminal: false }
    - { name: EKYC_PENDING, terminal: false }
    - { name: SCREENING_PENDING, terminal: false }
    - { name: DECISION_PENDING, terminal: false }
    - { name: IN_REVIEW, terminal: false }
    - { name: SIGNING_PENDING, terminal: false }
    - { name: PROVISIONING, terminal: false }
    - { name: MANUAL_RECOVERY, terminal: false }
    - { name: COMPENSATING, terminal: false }
    - { name: COMPLETED, terminal: true }
    - { name: REJECTED, terminal: true }
    - { name: EXPIRED, terminal: true }
    - { name: CANCELLED, terminal: true }
    - { name: FAILED, terminal: true }
  transitions:
    - { from: DRAFT, event: application-submitted, to: EKYC_PENDING }
    - { from: DRAFT, event: draft-expired, to: EXPIRED }
    - { from: DRAFT, event: customer-cancelled, to: CANCELLED }
    - { from: EKYC_PENDING, event: ekyc-completed, to: SCREENING_PENDING }
    - { from: EKYC_PENDING, event: recapture-requested, to: DRAFT, recovery: true }
    - { from: EKYC_PENDING, event: ekyc-failed, to: REJECTED }
    - { from: EKYC_PENDING, event: step-timed-out, to: DRAFT, recovery: true }
    - { from: EKYC_PENDING, event: customer-cancelled, to: CANCELLED }
    - { from: SCREENING_PENDING, event: screening-completed, to: DECISION_PENDING }
    - { from: SCREENING_PENDING, event: step-timed-out, to: DRAFT, recovery: true }
    - { from: SCREENING_PENDING, event: customer-cancelled, to: CANCELLED }
    - { from: DECISION_PENDING, event: risk-approved, to: SIGNING_PENDING }
    - { from: DECISION_PENDING, event: review-required, to: IN_REVIEW }
    - { from: DECISION_PENDING, event: risk-rejected, to: REJECTED }
    - { from: DECISION_PENDING, event: step-timed-out, to: DRAFT, recovery: true }
    - { from: DECISION_PENDING, event: customer-cancelled, to: CANCELLED }
    - { from: IN_REVIEW, event: review-approved, to: SIGNING_PENDING }
    - { from: IN_REVIEW, event: review-rejected, to: REJECTED }
    - { from: IN_REVIEW, event: information-requested, to: DRAFT, recovery: true }
    - { from: IN_REVIEW, event: customer-cancelled, to: CANCELLED }
    - { from: SIGNING_PENDING, event: terms-signed, to: PROVISIONING }
    - { from: SIGNING_PENDING, event: signing-expired, to: EXPIRED }
    - { from: SIGNING_PENDING, event: customer-cancelled, to: CANCELLED }
    - { from: PROVISIONING, event: account-created, to: COMPLETED }
    - { from: PROVISIONING, event: screening-outdated, to: SCREENING_PENDING, recovery: true }
    - { from: PROVISIONING, event: attempts-exhausted, to: MANUAL_RECOVERY }
    - { from: MANUAL_RECOVERY, event: operator-retried, to: PROVISIONING, recovery: true }
    - { from: MANUAL_RECOVERY, event: operator-abandoned, to: COMPENSATING }
    - { from: COMPENSATING, event: compensation-completed, to: FAILED }
related_decisions:
  - DEC-010
  - DEC-011
  - DEC-013
  - DEC-016
  - DEC-017
tags:
  - onboarding
  - ekyc
---

# PRD-001: Onboarding Core

## Overview

The onboarding core opens a payment account for a new individual customer from the mobile app,
without a branch visit. One workflow owns each application from the first screen to the open account.

This document covers the orchestrator and the nine services it directs.
[PRD-002](PRD-002-integration-adapters.md) covers the adapters to outside systems, and
[PRD-003](PRD-003-data-platform.md) covers databases, events, images and the audit log. Numeric
targets are proposals until this document is approved.

```mermaid
flowchart TD
  BFF["Mobile BFF and review console"] -->|"REST, one idempotency key per step"| ORC["onboarding (orchestrator)"]
  ORC <-->|"commands and results"| CAP["application, identity, document"]
  ORC <-->|"commands and results"| CHK["ekyc, screening, risk, review"]
  ORC <-->|"commands and results"| FIN["provisioning, notification"]
  CAP --> INT["integration (PRD-002)"]
  CHK --> INT
  FIN --> INT
  ORC --> DATA["PostgreSQL, Kafka, audit log (PRD-003)"]
```

### Services

Each service has its own directory under `services/`, its own database and its own contracts. Names
are single words because Kafka channel names allow no hyphen in the service part
([DEC-010](../../knowledge/decisions/DEC-010-event-contracts-and-broker.md)).

| Service | Owns | Must never do |
| --- | --- | --- |
| `onboarding` | Workflow state, timers, retries, compensation, application status | Hold images or identity numbers |
| `application` | Customer data and its versions, consent | Change the application status |
| `identity` | One-time passwords, device binding, credentials | Activate a credential before the account exists |
| `document` | ID images, selfie, signed terms | Return an image without a grant |
| `ekyc` | Chip check, text extraction, liveness, face match | Decide whether the customer is accepted |
| `screening` | Sanctions, politically exposed person and duplicate checks | Reject a customer on its own |
| `risk` | Rules, score and the resulting outcome | Approve when an input is missing |
| `review` | Case queue and four-eyes approval | Let one person decide a case alone |
| `provisioning` | Customer record (CIF) and account creation | Create twice for one application |
| `notification` | Push, SMS and email messages | Block the workflow when a message fails |

### Application status

The frontmatter holds the complete state machine. The usual path is:

```mermaid
stateDiagram-v2
  [*] --> DRAFT
  DRAFT --> EKYC_PENDING: submitted
  EKYC_PENDING --> SCREENING_PENDING: completed
  EKYC_PENDING --> DRAFT: recapture requested
  SCREENING_PENDING --> DECISION_PENDING: completed
  DECISION_PENDING --> SIGNING_PENDING: approved
  DECISION_PENDING --> IN_REVIEW: review required
  DECISION_PENDING --> REJECTED: rejected
  IN_REVIEW --> SIGNING_PENDING: approved
  IN_REVIEW --> REJECTED: rejected
  SIGNING_PENDING --> PROVISIONING: signed
  PROVISIONING --> COMPLETED: account created
  PROVISIONING --> MANUAL_RECOVERY: attempts exhausted
  COMPLETED --> [*]
  REJECTED --> [*]
```

### Commands and results

Channel names follow `<service>.<event-name>.v<major>`. The transport is the recommendation of
[DEC-016](../../knowledge/decisions/DEC-016-onboarding-service-architecture.md) Q2, which is pending.

| Step | Command from `onboarding` | Result |
| --- | --- | --- |
| Phone and device | REST call to `identity` | REST response |
| Customer data and consent | REST call to `application` | REST response |
| eKYC | `onboarding.ekyc-requested.v1` | `ekyc.check-completed.v1` |
| SIM owner check | `onboarding.phone-owner-requested.v1` | `identity.phone-owner-checked.v1` |
| Screening | `onboarding.screening-requested.v1` | `screening.check-completed.v1` |
| Risk decision | `onboarding.decision-requested.v1` | `risk.decision-made.v1` |
| Case review | `onboarding.review-requested.v1` | `review.case-decided.v1` |
| Signing | `onboarding.signing-requested.v1` | `document.terms-signed.v1` |
| Account | `onboarding.provisioning-requested.v1` | `provisioning.account-created.v1` |
| Message | `onboarding.status-changed.v1` | `notification.message-sent.v1` |

## Problem Statement

Opening an account needs an identity check, screening, a risk decision, a signature and records in
the core banking system. These steps take between seconds and days, and any of the outside systems
can stop in the middle. Without one owner of the process, a stopped step leaves an application with
no known state, a repeated request can create a second customer record, and the bank cannot show why
a customer was accepted.

## Goals

- Let a new customer open an account in one session when no manual review is needed.
- Let a customer stop at any step and continue later without entering data again.
- Create one customer record and one account for each approved application.
- Record who or what made each check and decision, with its inputs and rule version.
- Keep accepting applications while an outside system is unavailable.

## Non-Goals

- Mobile screens, the eKYC SDK and device integrity checks in the app.
- The gateway, the mobile BFF and the user interface of the review console.
- Business customers, joint accounts, foreign currency accounts and customers without a chip ID card.
- Cards, loans and other products after the first account is open.
- Transaction limits and periodic identity renewal after onboarding.

## Functional Requirements

### Orchestrator

- **FR-001**: `onboarding` MUST create an application in status `DRAFT` when a customer starts, and MUST return the existing application when the same verified phone number already has one that is not terminal.
- **FR-002**: `onboarding` MUST be the only writer of the application status. Other services MUST report results and MUST NOT offer an API or event that sets the status.
- **FR-003**: `onboarding` MUST commit each status change together with its timer, its outgoing command and its audit entry in one local database transaction.
- **FR-004**: Every step request MUST carry an `Idempotency-Key` header. The same key with the same body MUST return the first response, and the same key with a different body MUST return HTTP 409.
- **FR-005**: `onboarding` MUST store timers durably: 30 days without activity for a draft, 24 hours for each automated check, and 7 days for signing. Due timers MUST fire after a restart.
- **FR-006**: `onboarding` MUST send an unanswered command again with exponential backoff and jitter, starting at 1 minute and capped at 1 hour, until the 24-hour step limit. It MUST then return the application to `DRAFT` with all captured data kept, and notify the customer.
- **FR-007**: `onboarding` MUST record a duplicate, late or out-of-order result and MUST NOT change the status because of it.
- **FR-008**: `onboarding` MUST offer a status resource with the status, the next action for the customer and a neutral reason code. It MUST NOT reveal a watchlist match, a fraud signal or a risk score.
- **FR-009**: `onboarding` MUST let the customer cancel in every non-terminal status before `PROVISIONING`.
- **FR-010**: `onboarding` MUST compensate in reverse order when an operator abandons an application: disable the credential, close the account and customer record that were created, and mark the signed terms void. Each step MUST be repeatable without a further effect.
- **FR-011**: `onboarding` MUST finish an application on the workflow version that it started with.
- **FR-012**: Every service MUST check that the caller's verified token and bound device own the application, and MUST return HTTP 404 otherwise.

### Application and consent

- **FR-013**: `application` MUST store each change of customer data as a new version with its source (chip, text extraction or customer) and MUST NOT overwrite an earlier version.
- **FR-014**: `application` MUST record consent with its purpose, text version and time before any ID image, chip data or face image is accepted.
- **FR-015**: `application` MUST NOT let the customer edit a field that was read from the chip.

### Identity

- **FR-016**: `identity` MUST issue a 6-digit one-time password that expires after 3 minutes, allows 5 wrong entries, and is stored only as a keyed hash. It MUST send at most 5 to one phone number in 60 minutes.
- **FR-017**: `identity` MUST bind the application to a key pair held in the device's secure hardware and verify a signed challenge on every later step.
- **FR-018**: `identity` MUST check through the telco adapter whether the phone number is registered to the applicant and report match, mismatch or unavailable.
- **FR-019**: `identity` MUST activate the customer's credential only after the account exists.

### Document

- **FR-020**: `document` MUST accept images of at most 10 MB, check the file type from its content, and store the SHA-256 digest with each file.
- **FR-021**: `document` MUST release a file only for a single-use grant that names the reader, the file and the purpose and expires after 60 seconds. Every read MUST be audited.
- **FR-022**: `document` MUST have the exact terms the customer saw signed through the e-signature adapter, and MUST keep the signed file with its signature evidence.

### eKYC

- **FR-023**: `ekyc` MUST verify that the chip data is authentic and unchanged and that the ID card is not expired, and MUST compare the chip data with the printed text.
- **FR-024**: `ekyc` MUST run liveness detection and match the selfie with the portrait from the chip.
- **FR-025**: `ekyc` MUST report `PASSED`, `INCONCLUSIVE`, `RECAPTURE` or `FAILED` with reason codes, and MUST store the scores, thresholds and vendor model version behind them. After 3 captures without a pass it MUST report `FAILED`.

### Screening

- **FR-026**: `screening` MUST check sanctions lists, politically exposed person lists and the bank's own blocklist, and MUST record the version of each list used.
- **FR-027**: `screening` MUST look for an existing customer or open application with the same identity number.
- **FR-028**: `screening` MUST repeat its checks when the last result is older than 24 hours at the start of provisioning. The customer MUST NOT have to sign again when the terms are unchanged.

### Risk decision

- **FR-029**: `risk` MUST return approve, review or reject from versioned rules and a score. The same inputs and rule version MUST give the same outcome.
- **FR-030**: `risk` MUST read scores and possible matches from the APIs of `ekyc` and `screening`, because result events carry only a check reference, an outcome and neutral reason codes.
- **FR-031**: `risk` MUST return review for a possible watchlist match, an `INCONCLUSIVE` eKYC result or a SIM owner mismatch, and MUST NOT approve while an input is missing.

### Case review

- **FR-032**: `review` MUST queue cases by age and risk and assign a case to one reviewer at a time.
- **FR-033**: `review` MUST require two different people: one proposes the outcome with a reason, and another confirms it. HTTP 403 MUST be returned when the same person attempts both.
- **FR-034**: `review` MUST mask the identity number and images until the reviewer opens them, and MUST audit each opening.

### Provisioning

- **FR-035**: `provisioning` MUST start only with an approved decision, signed terms and a current screening result.
- **FR-036**: `provisioning` MUST use the application ID as the unique reference in the core banking system. After an unknown outcome it MUST look up that reference before it sends a creation request again.
- **FR-037**: `provisioning` MUST report exhausted attempts after 5 failed tries so that an operator can retry or abandon the application.

### Notification

- **FR-038**: `notification` MUST send a message when an application needs customer action or reaches a terminal status, and MUST try SMS when push is not delivered within 5 minutes.
- **FR-039**: `notification` MUST NOT include an identity number, a full account number or a rejection reason in a message. A failed message MUST NOT change the application status.

## Non-Functional Requirements

- **NFR-001**: Step requests MUST respond within 500 ms at p95 with 50 requests per second, excluding file uploads.
- **NFR-002**: At least 99.5% of requests to each service MUST complete without a server error over 30 days.
- **NFR-003**: At least 90% of applications without manual review MUST reach a decision within 60 seconds of submission, and an open account within 120 seconds of signing.
- **NFR-004**: The core MUST process 10,000 applications per day and 1,000 in the busiest hour.
- **NFR-005**: The number of duplicate customer records or accounts created for one application MUST be 0, including after restarts and repeated messages.
- **NFR-006**: Due timers MUST fire within 60 seconds, also after a restart of every instance.
- **NFR-007**: 100% of status changes, checks and decisions MUST have an audit entry.
- **NFR-008**: Logs, traces, metrics and events MUST contain 0 identity numbers, names, images, one-time passwords or biometric scores.
- **NFR-009**: At least 95% of review cases MUST be decided within 8 working hours, and a case older than 4 working hours MUST raise an alert.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-008): A customer starts, closes the app, starts again with the same phone number and gets the same application with its next action.
- **AC-002** (Refs: FR-002): No contract of the other nine services has an operation or event that sets the application status.
- **AC-003** (Refs: FR-003, FR-005, NFR-006): `onboarding` is stopped after a commit and before the command is sent. After the restart the command is sent and the timer fires within 60 seconds of its due time.
- **AC-004** (Refs: FR-004): Repeating a step with the same key and body returns the first response, and a changed body returns HTTP 409.
- **AC-005** (Refs: FR-006, FR-007): With `ekyc` stopped for 24 hours, the application returns to `DRAFT` with its data and the customer is notified. A result that arrives later is recorded and changes nothing.
- **AC-006** (Refs: FR-009): Cancelling is accepted in each status from `DRAFT` to `SIGNING_PENDING` and refused with HTTP 409 in `PROVISIONING`.
- **AC-007** (Refs: FR-010): After an operator abandons an application whose account creation failed, the credential is disabled, the customer record is closed and the status is `FAILED`. Running the compensation again changes nothing.
- **AC-008** (Refs: FR-011): An application started before a workflow release completes with the earlier steps.
- **AC-009** (Refs: FR-012): A valid token of another customer gets HTTP 404 for the application in every service.
- **AC-010** (Refs: FR-013, FR-015): Correcting an address creates version 2 and keeps version 1. A change to the name read from the chip is refused.
- **AC-011** (Refs: FR-014, FR-020): An upload without recorded consent, above 10 MB or with content that is not an accepted image type is refused and not stored.
- **AC-012** (Refs: FR-016): A one-time password is refused after 3 minutes and after 5 wrong entries, and the sixth send within 60 minutes is refused.
- **AC-013** (Refs: FR-017, FR-019): A step signed by another device is refused, and authentication with the new credential fails until the status is `COMPLETED`.
- **AC-014** (Refs: FR-021, FR-034): A grant works once, fails after 60 seconds, and each opened image has an audit entry with the reader and purpose.
- **AC-015** (Refs: FR-022, FR-035): Provisioning does not start without signed terms, and the digest of the signed file matches the terms shown to the customer.
- **AC-016** (Refs: FR-023, FR-024, FR-025): Changed chip data, an expired card, a replayed video and a different face each fail to pass, and the third failed capture reports `FAILED`.
- **AC-017** (Refs: FR-018, FR-026, FR-031): A possible sanctions match and a SIM owner mismatch each lead to `IN_REVIEW`, and the status resource shows neither reason.
- **AC-018** (Refs: FR-027): An applicant whose identity number belongs to an existing customer does not get a second customer record.
- **AC-019** (Refs: FR-028): An application signed 3 days after screening is screened again before an account is created, and the customer does not sign again.
- **AC-020** (Refs: FR-029, FR-030): Replaying stored inputs with the stored rule version gives the stored outcome for 1,000 recorded decisions.
- **AC-021** (Refs: FR-032, FR-033, NFR-009): Two reviewers cannot hold one case together, a proposer who confirms gets HTTP 403, and a case older than 4 working hours raises an alert.
- **AC-022** (Refs: FR-036, FR-037, NFR-005): The core banking system creates the customer record but its response is lost. Provisioning finds the record by reference, and one customer record and one account exist.
- **AC-023** (Refs: FR-038, FR-039): With push and SMS both failing, the application still completes, and no message template contains an identity number or rejection reason.
- **AC-024** (Refs: NFR-001, NFR-002, NFR-003, NFR-004): A load test with 1,000 applications in one hour meets the response, error and completion targets.
- **AC-025** (Refs: NFR-007, NFR-008): For 100 completed test applications, every step has an audit entry, and a search of logs, traces and events finds none of the test identity data.

```gherkin
Feature: Digital onboarding

  Scenario: An application without findings opens an account
    Given a submitted application with consent and a bound device
    When eKYC passes, screening finds no match and the risk outcome is approve
    And the customer signs the terms
    Then one customer record and one account exist for the application
    And the application status is "COMPLETED"

  Scenario: The core banking response is lost
    Given an application in status "PROVISIONING"
    And the core banking system created the customer record but the response was lost
    When provisioning tries again
    Then it finds the customer record by the application reference
    And no second customer record is created

  Scenario: One reviewer cannot approve alone
    Given a case for which reviewer "R1" proposed approval
    When reviewer "R1" confirms the proposal
    Then the response status is 403
    And the application status remains "IN_REVIEW"
```

## Rollout and Metrics

New applications are controlled by the `onboarding.features.new-applications-enabled` feature flag,
default off. Roll out in this order:

1. Bank staff only, with every application sent to manual review, for 2 weeks.
2. 5% of new customers, then 25%, then 100%, with at least 1 week at each level.

Turn the flag off as the rollback when a duplicate customer record is found, when the server error
rate exceeds 0.5% for 5 minutes, or when more than 5% of applications in one hour reach
`MANUAL_RECOVERY`. Applications already started continue to their end.

Track these metrics without personal data in labels:

- `kbi.onboarding.applications.started` and `kbi.onboarding.applications.finished`, by final status;
- `kbi.onboarding.steps.duration` and `kbi.onboarding.steps.timeouts`, by step;
- `kbi.onboarding.recovery.waiting`, the applications in `MANUAL_RECOVERY`.

Success after 90 days at 100%: at least 60% of started applications complete, and at least 80% of
completed ones need no manual review.

## Open Questions

- Do you accept the workflow and transport recommendations of DEC-016 Q1 and Q2?
- Do you accept the record periods of DEC-017 Q3? Until then the 1-year audit period of DEC-013 K11 Q13f applies, not the 1,827 days in the frontmatter.
- Which customers are in the first release? This draft assumes Vietnamese citizens aged 18 or over; Circular 25/2025/TT-NHNN is reported to allow electronic opening from age 15.
- Which credential does the customer get: passkey, PIN or password? A password adds the password policy rules to this document.
- Which eKYC thresholds, watchlists and risk rules does compliance approve?
- Does compliance confirm the one-time password limits, the consent texts and the two-person review?
- Are the volume, time and success targets right? They are assumptions, not measured figures.
