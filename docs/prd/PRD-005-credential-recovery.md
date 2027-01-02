---
id: PRD-005
title: Credential Recovery
service: identity
status: draft
owner: Repository owner
reviewers:
  - Repository owner (security review)
target_release: 0.3.0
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
  - name: Check and review commands, and domain events
    protocol: kafka
    on_failure: transactional-outbox
state_machine:
  states:
    - { name: STARTED, terminal: false }
    - { name: CHECKING, terminal: false }
    - { name: IN_REVIEW, terminal: false }
    - { name: WAITING, terminal: false }
    - { name: COMPLETED, terminal: true }
    - { name: REJECTED, terminal: true }
    - { name: EXPIRED, terminal: true }
    - { name: CANCELLED, terminal: true }
  transitions:
    - { from: STARTED, event: evidence-submitted, to: CHECKING }
    - { from: STARTED, event: start-expired, to: EXPIRED }
    - { from: STARTED, event: customer-cancelled, to: CANCELLED }
    - { from: CHECKING, event: checks-passed, to: WAITING }
    - { from: CHECKING, event: checks-passed-with-earlier-credential, to: COMPLETED }
    - { from: CHECKING, event: review-required, to: IN_REVIEW }
    - { from: CHECKING, event: checks-failed, to: REJECTED }
    - { from: CHECKING, event: recapture-requested, to: STARTED, recovery: true }
    - { from: CHECKING, event: step-timed-out, to: STARTED, recovery: true }
    - { from: CHECKING, event: customer-cancelled, to: CANCELLED }
    - { from: IN_REVIEW, event: review-approved, to: WAITING }
    - { from: IN_REVIEW, event: objection-dismissed, to: COMPLETED }
    - { from: IN_REVIEW, event: information-requested, to: STARTED, recovery: true }
    - { from: IN_REVIEW, event: review-rejected, to: REJECTED }
    - { from: IN_REVIEW, event: customer-cancelled, to: CANCELLED }
    - { from: WAITING, event: wait-ended, to: COMPLETED }
    - { from: WAITING, event: objection-received, to: IN_REVIEW }
    - { from: WAITING, event: customer-cancelled, to: CANCELLED }
related_decisions:
  - DEC-016
  - DEC-017
  - DEC-019
  - DEC-027
  - DEC-030
  - DEC-032
  - DEC-043
  - DEC-045
tags:
  - identity
  - recovery
  - passkey
---

# PRD-005: Credential Recovery

## Overview

This document lets a customer with an open account replace a lost, stolen or broken device, or a lost
passkey, without a branch visit. It also lets the customer or bank staff block the old credentials at once.

[PRD-001](PRD-001-onboarding-core.md) left this out and requires it before a launch to real customers.
Release 0.3.0 is for learning. It runs only in the local stack, with synthetic data, and its numeric
targets are assumptions that tests check.

This draft follows the recommended options of
[DEC-045](../../knowledge/decisions/DEC-045-credential-recovery-choices.md). The repository owner has not
chosen them yet.

```mermaid
flowchart LR
  APP["App on the new device"] --> BFF["gateway and bff"]
  OLD["App on the old device"] --> BFF
  STAFF["Support and reviewers"] --> CON["console"]
  BFF --> IDN["identity: recovery and credentials"]
  CON --> IDN
  CON --> REV["review"]
  IDN <-->|"commands and results"| EK["ekyc"]
  IDN <-->|"commands and results"| REV
  IDN --> NOT["notification"]
  EK --> DOC["document: new captures and onboarding selfie"]
  EK --> INT["integration: chip and face checks"]
```

### Situations

| Situation | What the customer still has | Result |
| --- | --- | --- |
| New device, old one works | Old device and passkey | Identity check, then replaced at once |
| Passkey deleted, device works | Device key | Identity check, then replaced at once |
| Device lost or broken | Phone number, on a replacement SIM card if needed | Identity check, then a 24-hour wait |
| Device stolen | The same | The old credentials are blocked first, then as above |
| Phone number lost or changed | ID card only | Not covered here; the customer gets the number back from the telco first |
| ID card lost as well | Phone number | Not covered until the customer has a new ID card |

The identity check is the same in every situation: a one-time password, the chip of the ID card, and a
live selfie. An earlier credential only removes the wait.

### Recovery status

```mermaid
stateDiagram-v2
  [*] --> STARTED
  STARTED --> CHECKING: evidence submitted
  CHECKING --> STARTED: recapture requested
  CHECKING --> COMPLETED: passed, earlier credential confirmed
  CHECKING --> WAITING: passed
  CHECKING --> IN_REVIEW: review required
  CHECKING --> REJECTED: failed
  IN_REVIEW --> WAITING: approved
  IN_REVIEW --> COMPLETED: objection dismissed
  IN_REVIEW --> REJECTED: rejected
  WAITING --> COMPLETED: 24 hours ended
  WAITING --> IN_REVIEW: objection received
  COMPLETED --> [*]
  REJECTED --> [*]
```

The frontmatter holds the complete state machine, with expiry, cancellation and time limits.

## Problem Statement

The passkey is the customer's only credential, and every step is tied to one device. A customer who loses
either has no way back to the account, and nobody can block a stolen device.

Recovery is also the way around the passkey. Whoever can replace it does not need to break it, so a weak
recovery lowers the protection of every account. Three facts make this concrete:

- A one-time password proves only who holds the SIM card. A thief with an unlocked phone holds it, and so
  does an attacker who talks the telco into a replacement SIM card.
- `ekyc` does not yet notice a changed chip field under a genuine security object
  ([DEC-030](../../knowledge/decisions/DEC-030-ekyc-choices.md)). An attacker could use the chip of their own
  card and put in the customer's identity number and their own portrait. The selfie would then match.
- `identity` registers and activates a passkey, but has no operation that checks one. Nobody can show today
  that a replaced passkey stopped working.

## Goals

- Let a customer replace a lost device or passkey from the app, with the ID card and a live selfie.
- Let a customer or bank staff block a lost or stolen device within 1 minute.
- Make recovery at least as hard for an attacker as opening an account in the customer's name.
- Tell the customer about every recovery on the channels that already exist, and give time to object.
- Leave one set of credentials active, never two.

## Non-Goals

- Changing the phone number or email address, and recovery without the registered phone number.
- Recovery in a branch, by video call or through a trusted contact.
- More than one device or passkey for one customer, and recovery codes.
- Authentication sessions and account functions in the app, such as balances and transfers.
- Transaction limits after a recovery. This document only publishes the time of the recovery for them.
- Mobile screens, device integrity checks and attestation of the authenticator.
- Recovery for staff accounts, which stays in the identity provider.

## Functional Requirements

### Blocking credentials

- **FR-001**: `identity` MUST let a customer who verified the registered phone number suspend the device key and passkey at once, without an identity check.
- **FR-002**: A person with the new role `support` MUST be able to suspend the credentials of a customer in `console` by phone number, with a reason code. The answer MUST NOT contain customer data.
- **FR-003**: `identity` MUST refuse a challenge, step token and passkey authentication for suspended credentials, except to object to a recovery (FR-017).
- **FR-004**: Only a completed recovery MUST end a suspension that the customer or support asked for. No staff role MUST have an operation that ends it or activates a credential.

### Starting a recovery

- **FR-005**: `identity` MUST start a recovery only for an application in status `COMPLETED`, and only after a one-time password to the registered phone number. The limits of PRD-001 FR-016 MUST apply, and a verification MUST start at most 1 recovery within 30 minutes of its confirmation.
- **FR-006**: Before the identity check has passed, a response MUST NOT contain a name, an identity number, an account number, a contact or the state of the earlier credentials. It MAY say that no account exists for the verified number.
- **FR-007**: `identity` MUST bind the recovery to a new key pair on the device that started it, and MUST verify a signed challenge on every later step. A token of a recovery MUST allow only the steps of that recovery, and MUST NOT open customer data, files or the status of the application.
- **FR-008**: A customer MUST have at most 1 open recovery. A start from another device MUST cancel the open one, and the new one MUST go to review.
- **FR-009**: `identity` MUST register the new passkey with user verification before the evidence is submitted, and MUST keep it inactive until the recovery is `COMPLETED`.

### Identity check

- **FR-010**: The app MUST record consent to the processing of images and chip data for recovery, with text version and time, before any of them is accepted.
- **FR-011**: `ekyc` MUST verify that the chip data is authentic and unchanged, including the hash of every data group and of the portrait against the signed security object, and that the ID card is not expired.
- **FR-012**: `ekyc` MUST compare the identity number of the chip with the one of the account. A different number MUST fail the check. A new ID card with the same identity number MUST be accepted.
- **FR-013**: `ekyc` MUST run liveness detection on the new selfie, and MUST match it with the portrait from the chip and with the selfie of the onboarding. All three MUST pass. The thresholds MUST come from a versioned configuration with a recorded approval.
- **FR-014**: After 3 captures without a pass, the recovery MUST become `REJECTED`. The response MUST NOT say which check failed.
- **FR-015**: A recovery MUST go to review when the check is inconclusive, when the SIM owner check does not answer with a match, when an objection was received, or when 3 recoveries of the customer ended without `COMPLETED` in the last 30 days.

### Waiting and objecting

- **FR-016**: After the identity check has passed, `identity` MUST suspend the earlier credentials and wait 24 hours before it activates the new ones. The wait MUST NOT apply when an earlier device key or passkey that was not suspended confirmed this recovery with a signed challenge.
- **FR-017**: The old device MUST be able to object with its device key or passkey, and support MUST be able to record an objection of a caller, until the recovery ends. An objection during the wait MUST move the recovery to review at once. An earlier one MUST take effect when the checks end.
- **FR-018**: `review` MUST apply the two-person rule of PRD-001 FR-033 to a recovery. It MUST mark the case as a recovery, name the neutral reasons for the review, and let the reviewer who holds the case open the new and the earlier selfie, each with an audit entry. When two people dismiss an objection, the recovery MUST complete without a further wait, so that repeated objections cannot block the customer.
- **FR-019**: The customer MUST be able to cancel a recovery from the new device until it ends.

### Replacing the credentials

- **FR-020**: `identity` MUST revoke the earlier device key and passkey and activate the new ones in one local transaction, together with the status, the audit entry and the outgoing event. A revoked credential MUST NOT become active again.
- **FR-021**: A recovery that ends without `COMPLETED` MUST delete the new key and passkey and lift the suspension of FR-016. A suspension by the customer or support MUST stay.
- **FR-022**: `identity` MUST offer an operation that checks an authentication with the passkey and answers only accepted or refused. It MUST accept only the active passkey, together with the active device key, over a single-use challenge.
- **FR-023**: `identity` MUST publish the replacement with its time and a neutral reason code, so that later services can limit transactions after a recovery.

### Messages, records and limits

- **FR-024**: `notification` MUST send a message when credentials are suspended and when a recovery starts, begins its wait, completes, is rejected or is cancelled. It MUST send push to the old device, SMS, and email when the customer gave an address, all at once and without waiting for a receipt. The message about the wait MUST say how to object.
- **FR-025**: A failed message MUST NOT stop a recovery, except that the 24 hours MUST start only when at least 1 channel has accepted the message about the wait.
- **FR-026**: `notification` MUST use the push target of the new device only after `COMPLETED`, and MUST delete the old one then.
- **FR-027**: Every step request MUST carry an `Idempotency-Key` header with the rules of PRD-001 FR-004, and timers MUST be durable: 24 hours without submission, 24 hours for the checks, and 24 hours of wait.
- **FR-028**: Every suspension, start, check, objection, decision, opening and replacement MUST have an audit entry with the actor and reason code.
- **FR-029**: The files and results of a completed or rejected recovery MUST be kept and erased with the application. Those of an expired or cancelled recovery MUST be erased after 30 days. A legal hold MUST stop both.
- **FR-030**: The test client MUST play the old and the new device for every covered situation in the table above.

## Non-Functional Requirements

- **NFR-001**: Step requests MUST respond through the gateway within 500 ms at p95, excluding file uploads, with 50 recoveries in one hour beside the load of PRD-004 NFR-001.
- **NFR-002**: A suspension MUST take effect for new challenges, tokens and authentications within 1 second, and for tokens already issued within 5 minutes.
- **NFR-003**: At least 90% of identity checks MUST end within 60 seconds of submission.
- **NFR-004**: Due timers MUST fire within 60 seconds, also after a restart of every instance.
- **NFR-005**: The number of customers with 2 active device keys or 2 active passkeys MUST be 0, including after restarts and repeated messages.
- **NFR-006**: Logs, traces, metrics, events and messages MUST contain 0 identity numbers, names, images, one-time passwords, tokens or biometric scores.
- **NFR-007**: At least 95% of recovery cases MUST be decided within 8 working hours, and a case older than 4 working hours MUST raise an alert.
- **NFR-008**: At least 99.5% of requests to the recovery operations MUST complete without a server error over 30 days.

## Acceptance Criteria

- **AC-001** (Refs: FR-005, FR-009, FR-016, FR-020, FR-022, FR-030): A customer without the old device passes the identity check. After 24 hours the new passkey is accepted and the old passkey and device key are refused.
- **AC-002** (Refs: FR-016, FR-030): A customer who confirms on the old device completes the replacement without a wait, and one whose passkey was deleted does so with the device key.
- **AC-003** (Refs: FR-001, FR-003, NFR-002): After a customer suspends the credentials, the next challenge and passkey authentication are refused, and a token issued before stops working within 5 minutes.
- **AC-004** (Refs: FR-002, FR-004): A support person suspends credentials by phone number and sees no customer data. A request of any staff role to end a suspension or activate a credential finds no such operation, and a reviewer who asks for a suspension gets HTTP 403.
- **AC-005** (Refs: FR-005, FR-006): A start without a phone verification, with one used before, or with one confirmed 31 minutes ago is refused. No response before the passed check contains a field of FR-006.
- **AC-006** (Refs: FR-007): A step signed by another device is refused, and the token of a recovery gets HTTP 404 for the data, files and status of the application in every service.
- **AC-007** (Refs: FR-008): A start from a second device cancels the first recovery, and the second one reaches `IN_REVIEW` although its checks pass.
- **AC-008** (Refs: FR-010): A capture without recorded consent for recovery is refused and not stored.
- **AC-009** (Refs: FR-011): Chip data with a genuine security object but a changed identity number, name or portrait fails the check.
- **AC-010** (Refs: FR-012, FR-013): An attacker with the customer's SIM card and their own genuine ID card fails. An attacker whose face matches a given portrait but not the onboarding selfie fails. A customer with a reissued ID card passes.
- **AC-011** (Refs: FR-013, FR-014): A replayed video fails, the third failed capture gives `REJECTED`, and the response names no check. A threshold version without a recorded approval is refused.
- **AC-012** (Refs: FR-015): An inconclusive check, a SIM owner mismatch, an unavailable SIM owner check and a fourth recovery in 30 days each reach `IN_REVIEW`, and the customer sees the same neutral reason for all.
- **AC-013** (Refs: FR-016, FR-021): A recovery that is cancelled during the wait makes the earlier credentials work again, unless the customer or support suspended them before. The new passkey is refused.
- **AC-014** (Refs: FR-017, FR-018): An objection from the old device during the wait moves the recovery to review, and nothing is activated when the 24 hours end. After two reviewers dismiss the objection, the recovery completes without a further wait. A proposer who confirms the own proposal gets HTTP 403.
- **AC-015** (Refs: FR-018, FR-028): Each opened selfie has an audit entry with the reader and the case, and every step of a completed recovery has an audit entry.
- **AC-016** (Refs: FR-019, FR-027): Repeating a step with the same key and body returns the first response, a changed body returns HTTP 409, and cancelling after `COMPLETED` returns HTTP 409.
- **AC-017** (Refs: FR-020, NFR-004, NFR-005): `identity` is stopped at each point of the replacement. After the restart exactly 1 device key and 1 passkey are active, and a due timer fires within 60 seconds.
- **AC-018** (Refs: FR-023, NFR-006): The published event has the time and reason code. A search of logs, traces, metrics, events and messages finds none of the test identity data.
- **AC-019** (Refs: FR-024, FR-025): Each event of FR-024 sends push, SMS and email. With all three channels failing, the 24 hours do not start, and they start when 1 channel accepts the message.
- **AC-020** (Refs: FR-026): Before `COMPLETED` the new device gets no push message, and afterwards the old one gets none.
- **AC-021** (Refs: FR-029): With a fixed clock, the files of a cancelled recovery are erased after 30 days and those of a completed one are kept with the application. A legal hold keeps both.
- **AC-022** (Refs: NFR-001, NFR-003, NFR-008): A load test with 50 recoveries in one hour beside 1,000 applications meets the response, check and error targets.
- **AC-023** (Refs: FR-018, NFR-007): A recovery case older than 4 working hours raises an alert, and the queue marks it as a recovery.

```gherkin
Feature: Credential recovery

  Scenario: A customer replaces a lost device
    Given a customer with an open account who has lost the device
    When the customer verifies the phone number and passes the identity check on a new device
    Then the earlier passkey is refused
    And the new passkey is accepted only after 24 hours

  Scenario: The owner objects
    Given a recovery in status "WAITING"
    When the old device objects to the recovery
    Then the recovery status is "IN_REVIEW"
    And no credential is activated until two reviewers have decided

  Scenario: A phone number alone is not enough
    Given an attacker who holds the SIM card of the customer
    When the attacker submits the chip of another ID card and a live selfie
    Then the recovery does not complete
    And the customer was told that a recovery started
```

## Rollout and Metrics

Recovery is controlled by the `identity.features.recovery-enabled` feature flag, default off. Release 0.3.0
turns it on only in the local stack. Suspending credentials has no flag, because a stolen device has to be
blocked at any time.

Turn the flag off as the rollback when a credential was replaced for the wrong person, when a customer has 2
active credentials, or when the server error rate exceeds 0.5% for 5 minutes. Open recoveries then stop
before the replacement and continue when the flag is on again. Suspensions stay.

Before a launch to real customers, these points MUST be recorded besides the conditions in
[PRD-001](PRD-001-onboarding-core.md#rollout-and-metrics):

- compliance confirmation of the identity check, the wait and the record periods under the rules of the State Bank of Vietnam for online banking;
- approval by the bank of the face match thresholds against the chip portrait and the onboarding selfie;
- a passed penetration test of the recovery, including the attacks of AC-009 and AC-010.

After a launch, send every recovery to review for the first 4 weeks.

Track these metrics without personal data in labels:

- `kbi.identity.recoveries.started` and `kbi.identity.recoveries.finished`, by final status;
- `kbi.identity.recoveries.objections`, which alerts above 0;
- `kbi.identity.recoveries.duration`, by step;
- `kbi.identity.suspensions`, by who asked.

## Open Questions

[DEC-045](../../knowledge/decisions/DEC-045-credential-recovery-choices.md) has the options and consequences of each question.

- Q1: What proves that the person is the customer? The draft assumes one-time password, chip and live selfie in every situation.
- Q2: How long is the wait before the new credentials work? The draft assumes 24 hours, and none with an earlier credential.
- Q3: Which recoveries do two reviewers decide? The draft assumes only those with a warning sign.
- Q4: Which service runs the recovery? The draft assumes `identity`.
