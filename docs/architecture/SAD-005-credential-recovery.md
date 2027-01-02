---
id: SAD-005
title: Credential Recovery Architecture
prd: PRD-005
status: approved
owner: Repository owner
reviewers:
  - Repository owner (security review)
approvers:
  - Repository owner
approved_at: 2027-01-02
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-002
  - DEC-010
  - DEC-013
  - DEC-016
  - DEC-017
  - DEC-018
  - DEC-019
  - DEC-027
  - DEC-030
  - DEC-032
  - DEC-034
  - DEC-043
  - DEC-045
  - DEC-046
tags:
  - identity
  - recovery
  - passkey
---

# SAD-005: Credential Recovery Architecture

## Overview

This document describes how the services meet [PRD-005](../prd/PRD-005-credential-recovery.md). No service is added.
`identity` gets a second state machine beside the one of `onboarding`, and ten other services get smaller changes.
[SAD-001](SAD-001-onboarding-core.md), [SAD-003](SAD-003-data-platform.md) and [SAD-004](SAD-004-onboarding-channels.md)
stay in force; this document names only what is new.

The design has one central idea: the new device key and passkey stay apart from the credentials in force until one local
transaction puts them in their place. Each application has room for exactly one set. No sequence of failures, repeated messages
or attacks can therefore leave two sets that work.

```mermaid
flowchart LR
  APP["App on the new or old device"] --> GW["gateway"] --> BFF["bff"]
  STAFF["Support and reviewers"] --> GW
  GW --> CON["console"]
  BFF --> IDN["identity: recovery, suspension, credentials"]
  BFF --> DOC["document"]
  BFF --> NOT["notification"]
  CON --> IDN
  CON --> REV["review"]
  IDN <-->|"commands and results"| EK["ekyc"]
  IDN <-->|"commands and results"| REV
  IDN -->|"recovery status"| DOC
  IDN -->|"recovery status"| NOT
  NOT -->|"message accepted"| IDN
  IDN -->|"REST"| APL["application"]
  IDN -->|"REST: SIM owner"| INT["integration"]
  EK -->|"REST"| DOC
  EK -->|"REST"| INT
  REV -->|"REST"| DOC
```

## Constraints

These points are decided and not reopened here.

| Constraint | Source |
| --- | --- |
| Full identity check in every situation, 24 hours of wait, review on a warning sign, `identity` runs the recovery, no wait after an approved review of a confirmed recovery, a block ends only with a recovery | [DEC-045](../../knowledge/decisions/DEC-045-credential-recovery-choices.md) Q1 to Q6 |
| Own state machine; Kafka for steps that finish later, REST where the customer waits | [DEC-016](../../knowledge/decisions/DEC-016-onboarding-service-architecture.md) Q1, Q2 |
| Outbox, inbox, references only in events, one owner for retries | [SAD-003](SAD-003-data-platform.md#runtime-view), [SAD-001](SAD-001-onboarding-core.md#one-owner-for-retries) |
| A message about the wait may be repeated after an unknown outcome; a dismissed objection removes the wait in 0.3.0; no recovery for a number with two open accounts | [DEC-046](../../knowledge/decisions/DEC-046-credential-recovery-risks.md) Q1 to Q3 |
| One data key per application in `document`; erasure and legal hold by application | [DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md) Q2, Q3 |
| A confirmed phone verification counts for 30 minutes and once | [DEC-043](../../knowledge/decisions/DEC-043-reuse-of-a-phone-verification.md) |
| The channels decide nothing; the service that owns a step checks the proof | [SAD-004](SAD-004-onboarding-channels.md#overview) |
| Local stack and synthetic data only | [PRD-005](../prd/PRD-005-credential-recovery.md#overview) |

## Building Blocks

### Parts of identity

| Part | Package | Responsibility |
| --- | --- | --- |
| Recovery table | `domain` | States and transitions of PRD-005; a pure function from state and event to state, commands and timers |
| Recovery rules | `domain` | From the check results, the warning signs and the confirmation to one event: wait, complete, review, capture again or reject |
| Recovery service | `application.service` | Locks the customer, applies one transition, and writes status, timer, command, event and audit entry in one transaction |
| Replacement | `application.service` | The only code that puts new credentials in force |
| Suspension service | `application.service` | Adds suspensions of a customer or of support; has no operation that ends one |
| Proofs | `adapter.out.crypto` | Recovery tokens, signatures of device keys and checks of a passkey authentication |
| Timer job | `adapter.in.scheduling` | Every 10 seconds, claims due timers with `FOR UPDATE SKIP LOCKED` |
| Check worker | `adapter.in.scheduling` | Asks `integration` for the SIM owner outside a transaction and stores the answer |

The state machine follows the design of [SAD-001](SAD-001-onboarding-core.md#parts-of-the-orchestrator), including one transition
table per version. The code is repeated, because services share no library.

### Changes in other services

| Service | Change |
| --- | --- |
| `ekyc` | Recovery check; comparison of the chip data with the signed hashes, for onboarding as well |
| `integration` | Operation that returns the signed hashes of a security object |
| `document` | Files of a recovery, uploaded after the application has ended |
| `application` | Consent purpose `RECOVERY`, bound to one recovery |
| `review` | Cases of the type recovery, with both selfies |
| `notification` | Messages about recoveries and suspensions; a push target that waits for the replacement |
| `bff`, `gateway` | Operations for recovery and suspension; an approved consent text for recovery; the limit for one-time passwords covers the new path |
| `console`, Keycloak | Role `support` and its page; recovery cases in the queue |
| `onboarding` | Answers a recovery token with HTTP 404 |

## Contracts

### API for the app

| Operation of `bff` | Owner | Proof sent to the owner |
| --- | --- | --- |
| Send and confirm a one-time password for a recovery or suspension | `identity` | Service token of `bff` |
| Suspend the credentials; start a recovery | `identity` | Service token of `bff`, with the phone verification in the body |
| Challenge and recovery token | `identity` | Service token of `bff`, with a signature of the new device key |
| Passkey options and passkey, consent, submission, status, cancellation | `identity` | Recovery token |
| File upload | `document` | Recovery token |
| Push target of the new device | `notification` | Recovery token |
| Challenge for the old device; confirmation or objection | `identity` | Service token of `bff`, with a signature of the earlier device key or passkey |
| Challenge for an authentication; check of the authentication | `identity` | Service token of `bff`, with both signatures |

The one-time password has its own path, `/v1/recovery-verifications`, and goes straight to `identity`. This has three effects:

- A verification belongs to one purpose. One that was made for a recovery cannot start an application, and the reverse.
- A suspension works while `onboarding` is down or its flag is off.
- The text message says what the code is for, so a customer who is asked for it on the phone is warned.

The limit of 5 messages to one number in 60 minutes counts both purposes together. Confirming a number that `identity` does not know
creates no customer.

### REST between services

| Provider | Operation | Caller | Rule |
| --- | --- | --- | --- |
| `identity` | Suspend by phone number; record an objection by phone number | Role `support` | The answer is `DONE` or `NO_ACCOUNT`, and nothing else |
| `identity` | Recovery by ID | `document` | Application ID, status and whether the consent is recorded |
| `application` | Consent with purpose and recovery ID | `identity` | Unique per recovery, purpose and text version |
| `application` | Customer data | `ekyc`, `identity` | Exists; `ekyc` reads the identity number of the account |
| `integration` | Signed hashes of a security object | `ekyc` | Checks the signature, then returns the hash algorithm and the hash of each data group |
| `document` | Files of a recovery; read grants for them | `ekyc`, `review` | Each grant works once within 60 seconds, as today |
| `ekyc` | Check by ID | `review` | Exists; names the type of the check and the two face scores |

### Channels

| Channel | Publisher | Readers |
| --- | --- | --- |
| `identity.recovery-status-changed.v1` | `identity` | `document`, `ekyc`, `review`, `notification` |
| `identity.credentials-suspended.v1` | `identity` | `notification` |
| `identity.credentials-replaced.v1` | `identity` | None yet; services that limit transactions later |
| `identity.recovery-check-requested.v1` | `identity` | `ekyc` |
| `ekyc.recovery-checked.v1` | `ekyc` | `identity` |
| `identity.recovery-review-requested.v1` | `identity` | `review` |
| `review.recovery-decided.v1` | `review` | `identity` |
| `notification.message-sent.v1` | `notification` | `identity`, which is new; the event gets the recovery ID and the new message kinds |

Every event carries the application ID as key and the recovery ID in its data. The results of a recovery have channels of their own,
because `onboarding` and `provisioning` read `review.case-decided.v1`. This keeps a decision about a recovery away from the consumers that
open accounts.

`identity.credentials-replaced.v1` has the time of the replacement and one of the codes `EARLIER_CREDENTIAL`, `WAIT_ENDED` and
`REVIEW_DECIDED`. All changes add operations, fields or channels, so no contract gets a new major version
([DEC-002](../../knowledge/decisions/DEC-002-vulnerability-and-api-compatibility-gates.md)). The one exception is the content of the
chip file, described in [Chip data](#chip-data).

## Data

### Tables of identity

| Table | Content |
| --- | --- |
| `device_binding`, `credential` | As today: the credentials in force, one row per application |
| `recovery` | Customer, application, phone verification, status, version, warning signs, confirmation, objection, ID of the consent |
| `recovery_credential` | New device key and new passkey of an open recovery |
| `recovery_transition`, `recovery_command`, `recovery_timer` | As in `onboarding` |
| `recovery_check` | Outcome of the SIM owner check and reference to the eKYC check, one row per submission |
| `credential_suspension` | Application, cause, actor, reason code, start and end |
| `revoked_credential` | Hashes of each replaced device key and passkey, with the time and the recovery; insert only |
| `step_request` | `Idempotency-Key`, SHA-256 of the body and first response |

### Rules and their mechanisms

| Rule | Mechanism |
| --- | --- |
| Never two active sets | The primary key of `device_binding` and `credential` is the application ID, as today; a replacement updates the row |
| At most 1 open recovery | Partial unique index on the customer where the status is not terminal |
| One recovery per phone verification | Unique `verification_id` in `recovery` |
| Independent causes of a suspension | One open row for each of the causes `CUSTOMER`, `SUPPORT` and `RECOVERY`; credentials work only when no row is open |
| A revoked credential stays revoked | A new device key or passkey whose hash is in `revoked_credential` or in force is refused |
| One writer | Every change of a recovery, a suspension or a credential first locks the row of the customer |
| One open command per step | Partial unique index on `recovery_command` |
| Same response for a repeated step | `step_request` with a unique key on recovery and `Idempotency-Key`, or on phone verification for a start and a suspension |

An account counts as open when `onboarding` reported `COMPLETED` and `provisioning` has not reported a closing date. `identity` already
receives both events.

### Files of a recovery

The application has ended, so `document` accepts no upload for it any more, and that stays so. Files of a recovery have a path of their own and the
kinds `CHIP`, `PORTRAIT` and `SELFIE`. Before it stores one, `document` asks `identity` for the recovery and continues only in the
status `STARTED` with a recorded consent. The files use the data key of the application and carry the recovery ID.

### Chip data

Today the app uploads fields that it read from the chip, and nobody compares them with the security object. The new content of a `CHIP` file is the
security object and the unchanged bytes of each data group. The check has four steps:

1. `integration` verifies the signature of the security object and returns the hash algorithm and the signed hashes.
2. `ekyc` computes the hash of every data group in the file. A difference, or a missing group for the personal data or the portrait, fails the check.
3. `ekyc` takes number, name, dates and portrait only from data groups that passed.
4. The SHA-256 of the uploaded `PORTRAIT` file has to equal that of the portrait in the data group, because the vendor reads the image
   through a grant of `document`.

`ekyc` does the same for new applications. PRD-001 FR-023 asks for it already, and a face that was accepted with changed chip data
would be the reference of each later recovery. A file in the old format counts as a missing capture, which uses up no attempt.

A recovery does not change the customer data. A reissued card leaves the stored document number and expiry date as they are.

### Records

| Records | End |
| --- | --- |
| Files, checks, cases and recovery rows of a `COMPLETED` or `REJECTED` recovery | With the application |
| The same of an `EXPIRED` or `CANCELLED` recovery | 30 days after the end |
| Device key and passkey of a recovery that did not complete | At once, in the transaction that ends it |
| Consent, suspensions, revoked hashes, messages | With the application |

Each service keeps the end of a recovery beside its `retention_state` and erases in the same daily job. The legal hold of the application is checked
for both. An erased recovery leaves an audit entry in the service. `audit` keeps waiting for confirmations of whole applications only, so each service
raises its own alert when a recovery is overdue for 24 hours.

## Runtime View

### A lost device

```mermaid
sequenceDiagram
  participant A as App, new device
  participant I as identity
  participant D as document
  participant E as ekyc
  participant N as notification
  A->>I: one-time password, then start with new device key
  Note over I: open account, no open recovery, STARTED
  I-)N: status STARTED
  N-->>A: push to the old device, SMS and email
  A->>I: signed challenge
  I-->>A: recovery token
  A->>I: consent, then new passkey
  A->>D: chip, portrait and selfie
  A->>I: submit
  I-->>A: CHECKING
  par
    I-)E: recovery-check-requested
    E->>E: chip, liveness, two face matches
    E-)I: recovery-checked
  and
    I->>I: SIM owner check through integration
  end
  Note over I: both stored, rules give WAITING, earlier credentials suspended
  I-)N: status WAITING
  N-)I: message-sent, first accepted channel
  Note over I: the 24 hours start
  I->>I: timer due, replacement in one transaction
  I-)N: status COMPLETED
```

The customer and the old device see every step through the messages. Nothing that the new device receives before `COMPLETED` names the
customer or the state of the earlier credentials.

### Starting

A start needs a verification for this purpose, confirmed at most 30 minutes ago. `identity` then decides under the lock of the customer:

| Situation | Result |
| --- | --- |
| No open account with this number | HTTP 404 with the code `NO_ACCOUNT` |
| Two open accounts with this number | The same answer, see [Two accounts under one number](#two-accounts-under-one-number) |
| No open recovery | New recovery |
| Open recovery with the same device key | That recovery |
| Open recovery with another device key | The open one becomes `CANCELLED`; the new one gets the warning sign `OTHER_DEVICE` |

Three ended recoveries without `COMPLETED` in the last 30 days give the new one the sign `REPEATED`. A recovery is erased 30 days after its end at the
earliest, so the count is complete.

### Two accounts under one number

`identity` knows one customer per phone number, and nothing stops a second account under it:

- `onboarding` refuses a start only while another application with this number is open. A completed one does not count.
- `screening` looks for an existing customer by identity number. It finds the same person, not another one.
- The SIM owner check sends another person to review, unless the telco has given the number to that person. Then nothing notices.

One recovery could not replace both sets of credentials, so a start gets `NO_ACCOUNT`, and a metric counts it. A suspension covers both
accounts. Because only a recovery ends it, **both customers then stay locked out, and no role can help them**. The owner accepted
this for release 0.3.0, which holds synthetic data only. A solution is a condition for a launch.

### From the results to a status

`identity` decides when both results of the open submission are stored. The first matching row counts:

| Condition | Event |
| --- | --- |
| `ekyc` reports `FAILED`, after the third capture without a pass | `checks-failed` |
| `ekyc` reports `RECAPTURE` | `recapture-requested` |
| `ekyc` reports `INCONCLUSIVE`, the SIM owner is not `MATCH`, or a warning sign or an objection exists | `review-required` |
| Passed, and an earlier credential confirmed | `checks-passed-with-earlier-credential` |
| Passed | `checks-passed` |

The warning signs are `OTHER_DEVICE`, `REPEATED` and, while the setting for the first weeks after a launch is on, `EVERY_CASE`. The customer
sees the same neutral reason for each of them.

### Confirming and objecting

The old device asks for a challenge with its application ID and signs the purpose, the recovery ID and the challenge together. A signature
made for a step token or for an objection is therefore useless as a confirmation. A passkey signs a challenge that `identity` stored with the same purpose
and recovery. No open recovery and an unknown application give the same HTTP 404.

| | Confirm | Object |
| --- | --- | --- |
| Credentials suspended | Refused | Accepted |
| Until | The checks or the review have ended; HTTP 409 in `WAITING` | The recovery ends |
| Effect | No wait later | `WAITING` becomes `IN_REVIEW` at once; earlier statuses keep it as a reason for review |

Three rules complete this:

1. **A later suspension cancels a confirmation.** When the customer or support suspends the credentials after the old device confirmed, the
   confirmation no longer counts. A thief who confirmed first thus gains nothing.
2. **The first objection counts.** Later ones of the same recovery are recorded in the audit log without effect, so they cannot restart a review without an end.
3. **An objection during a review opens a new case.** `identity` replaces the open review command by one with the new reason, and `review` closes
   the earlier case. A decision of the earlier case arrives too late and has no effect, because its command is no longer open. Two people therefore always decide
   with the objection in view.

### Decisions of a review

| Outcome | Objection exists | Confirmed by an earlier credential | Neither |
| --- | --- | --- | --- |
| Approve | `objection-dismissed`, completes | `review-approved-with-earlier-credential`, completes | `review-approved`, waits 24 hours |
| Reject | `review-rejected` | `review-rejected` | `review-rejected` |
| More information | `information-requested` | `information-requested` | `information-requested` |

The counter of captures continues after a request for information.

### Replacement

Every way to `COMPLETED` ends at the same code. The step that allows the replacement only writes a timer, which takes the place of the other timers of the
recovery: due after 24 hours in `WAITING`, at once in the other cases. The timer job then does all of this in one transaction:

1. Lock the customer, read the recovery again and apply the rules again. A cancellation, an objection or a suspension that cancelled the confirmation
   and came first wins.
2. Stop when the feature flag is off. The timer stays due.
3. Write the hashes of the earlier device key and passkey to `revoked_credential`.
4. Write the new device key and passkey into the rows of `device_binding` and `credential`, as active.
5. End every open suspension of the application and delete the row in `recovery_credential`.
6. Set `COMPLETED`, and insert the audit entry and both events into the outbox.

A process that stops anywhere before the commit leaves the earlier state and a due timer.

### Messages

`notification` plans push, SMS and email at the same moment for each message of this document. The 5 minutes before the SMS of PRD-001 do not apply.

- **The wait.** The first `message-sent` about the wait starts the 24 hours. When no channel accepted the message in its 3 tries, `notification` tries all channels
  again each hour, as long as the status is `WAITING`. Here it also repeats an SMS or email with an unknown outcome, so the customer may get it more than once.
  Each round uses a new message reference, because `integration` answers a known one with the stored outcome and sends nothing.
  This is an exception to DEC-034 for this message only. An alert comes after 1 hour without an accepted message.
- **Push target.** The target of the new device is stored with the recovery. When `COMPLETED` arrives, one transaction replaces the earlier target, drops
  earlier push messages that are still due, and plans the message about the completion. That one goes to the new device. Without a new target, the earlier
  one is deleted all the same. A recovery that ends otherwise deletes the new one.

### Passkey options

The user handle in the options of a recovery is a random value and not the customer ID. An authenticator replaces a passkey that has the same user
handle and the same relying party. With the customer ID, registering the new passkey on a device that still has the old one would delete the old one, and a cancelled
recovery could not give it back.

## Security

### Callers

| Caller | Proof | Reaches |
| --- | --- | --- |
| Person with the SIM card | Confirmed phone verification | Suspend; start a recovery; learn that no account exists |
| New device | Recovery token, 5 minutes, issued for a signature over a single-use challenge | Steps, files and push target of this recovery |
| Old device | Signature of the earlier device key or passkey | Confirm or object |
| Support | Keycloak token with the role `support` | Suspend and record an objection, by phone number |
| Reviewer | Keycloak token with the role `reviewer` | Recovery cases, as other cases |
| Service | Keycloak token with one audience | The operations in [REST between services](#rest-between-services) |

### Recovery token

The token has the claim `rec` with the recovery ID and no claim `app`. Its audiences are `identity`, `document`, `notification` and `onboarding`. The
services accept `rec` only on the paths of that recovery and answer every path of an application with HTTP 404. `onboarding` has no such path; it is an
audience only so that it gives this answer and not HTTP 401. The token never contains the application ID or the customer ID.

### Suspended credentials

`identity` refuses a step token challenge, a step token, a confirmation and an authentication as soon as the suspension is committed. A step token that was
issued before ends after at most 5 minutes, because the other services check it without asking `identity`.

Support and customers can only add a suspension. No contract has an operation that ends one or activates a credential, so no role can be
given that right by mistake.

### Support page

The console sends the phone number in the body of a form and shows only the answer `DONE` or `NO_ACCOUNT`. Both are audited with the person and
the reason code, so a search for customers by trying numbers is visible. The reason codes are a closed list without free text. The role sees no other page.

### Authentication with the passkey

The operation checks a passkey assertion with user verification and a signature of the device key, both over the same single-use challenge. It answers
`ACCEPTED` or `REFUSED`, without a reason, and issues no token. A signature counter that did not increase refuses the authentication, unless the
authenticator always reports 0.

### What an attacker needs

| Attacker holds | Stopped by |
| --- | --- |
| The SIM card | Chip of the customer's card and a live face that matches |
| The SIM card and an own genuine card | Identity number of the chip against the account |
| The same, with a changed number or portrait | Signed hashes of the data groups |
| The SIM card and the customer's card | Liveness and the match with the onboarding selfie |
| The unlocked phone | The same checks; a confirmation there only removes the wait |
| All of it and a face that deceives the vendor | Messages, 24 hours and the objection, unless the attacker also confirms with the unlocked phone |

### Logs and metrics

Log and metric fields come from the existing allow-lists, which get the recovery ID for logs only. Scores stay in `ekyc` and are shown to reviewers only.
The metrics of PRD-005 have the final status, the step and the kind of caller as labels.

## Failure Handling

### Retries

`identity` owns the retries of a recovery, as `onboarding` does for an application: the open command is sent again after 1, 2, 4, 8, 16 and 32 minutes, then
each hour. For the checks this ends after 24 hours. For a review it goes on while the status is `IN_REVIEW`. `ekyc` publishes nothing when a
provider is down and keeps the files.

The SIM owner check asks once per submission, and `integration` repeats the provider call within its limits. No answer counts as `UNAVAILABLE` and leads to
a review. When `application` cannot be read, nobody was asked, and the worker tries again in the rhythm of the commands.

### Failures and reactions

| Failure | Reaction |
| --- | --- |
| `identity` stops during the replacement | The transaction rolls back; the timer is still due and fires within 60 seconds after the restart |
| `ekyc` or a provider down for 24 hours | `step-timed-out` returns the recovery to `STARTED`; files and passkey stay |
| Kafka down | Commands and events wait in the outbox. Suspension, objection and a due replacement work, because they need only the database |
| All message channels down | The wait does not start; alert after 1 hour; the customer can still cancel |
| `notification` down | The same, until it reads the events |
| `onboarding` down | No effect on a suspension or recovery |
| `document` or `application` down | The step gets HTTP 503 with `Retry-After` |
| Late or repeated result | Recorded in `recovery_transition` without effect |
| Upload in progress at the submission | The file is stored, and `ekyc` uses the newest complete file of each kind, as today |
| Account closes during a recovery | The recovery goes on; no new one can start. The records end with the closing date |
| Recovery flag off | A start gets HTTP 503. Open recoveries continue up to the replacement. Suspension and objection work |

## Deployment

No container is added. Kafka gets seven channels with the access rules of [SAD-003](SAD-003-data-platform.md#security), and the realm gets the role
`support`. Delivery applies the role and the new scopes between services to a running Keycloak, as it does for the service clients.

| Setting | Local stack |
| --- | --- |
| `identity.features.recovery-enabled` | Off at delivery, then on |
| `identity.recovery.review-every-case` | Off |
| `bff.features.journey-enabled` | On. It no longer covers the one-time password for this purpose, the suspension and the objection |

The thresholds for a recovery are a new section in a new version of the policy file of `ekyc`, with one pair of values for each face match. The startup
check of [SAD-001](SAD-001-onboarding-core.md#versioned-policies) refuses a file without an approval. The shipped approval is for test data only, as in
[DEC-030](../../knowledge/decisions/DEC-030-ekyc-choices.md).

### Order of building

1. `integration`, `ekyc`, the simulator and the test client: chip data with signed hashes, used by onboarding.
2. `identity`: suspension and the check of an authentication. This already lets a customer block a device.
3. `application`, `document`, `ekyc`, `review` and `notification`: their parts of a recovery, each able to run before `identity` sends anything.
4. `identity`: the recovery, with tests that stop the process at each point of the replacement.
5. `onboarding`, `bff`, `gateway`, the realm role and the pages of `console`.
6. The test client as old and new device, the attacks of PRD-005 AC-009 and AC-010, then the load test.

The rollback is the flag. An image of `identity` from before step 2 ignores suspensions, so it is not delivered again after that step.

Each change updates the C4 model, the service level objectives and the runbooks of its service.

## Requirement Coverage

| Requirement | How it is met |
| --- | --- |
| FR-001 | Suspension with a phone verification, in one local transaction, without a flag |
| FR-002 | Operation for the role `support` with the answers `DONE` and `NO_ACCOUNT` |
| FR-003 | Each proof except an objection requires that no row in `credential_suspension` is open |
| FR-004 | Only the replacement ends the causes `CUSTOMER` and `SUPPORT`; no contract has another operation |
| FR-005 | Open account from two known events; verification with its own purpose, 30 minutes and a unique use; shared limit per number |
| FR-006 | Responses from an allow-list of status, next action and neutral reason; a token without application ID |
| FR-007 | Recovery token with the claim `rec`, issued only for a signed challenge; HTTP 404 on paths of an application |
| FR-008 | Partial unique index; cancellation and new start in one transaction; sign `OTHER_DEVICE` |
| FR-009 | Registration into `recovery_credential`; submission is refused without a passkey |
| FR-010 | Consent `RECOVERY` with the recovery ID in `application`; `document` refuses a file before it |
| FR-011 | Signed hashes from `integration`, compared in `ekyc` for every data group and the portrait; expiry date from a verified group |
| FR-012 | Identity number of the verified chip against `application`; document number not compared |
| FR-013 | One liveness check and two face matches, thresholds from the approved policy version |
| FR-014 | Counter of captures per recovery in `ekyc`; neutral reason in the response |
| FR-015 | Recovery rules over outcome, SIM owner, objection and warning signs |
| FR-016 | Cause `RECOVERY` with the change to `WAITING`; 24-hour timer; no wait with a valid confirmation, also after a review |
| FR-017 | Objection with an earlier credential in spite of a suspension, or by support; takes effect in `WAITING` at once |
| FR-018 | Case type recovery with reasons; grants for both selfies with audit entries; `objection-dismissed` completes |
| FR-019 | Cancellation with the recovery token in every open status |
| FR-020 | Replacement in one transaction; `revoked_credential` refuses a return |
| FR-021 | End of a recovery deletes `recovery_credential` and closes only the cause `RECOVERY` |
| FR-022 | Check of passkey and device key over one challenge, against the rows in force |
| FR-023 | `identity.credentials-replaced.v1` with time and reason code |
| FR-024 | Messages for suspension and status changes on all channels at once |
| FR-025 | The first `message-sent` about the wait starts the timer; no other transition depends on a message |
| FR-026 | Waiting push target, exchanged when `COMPLETED` arrives |
| FR-027 | `step_request` and `recovery_timer` |
| FR-028 | Audit entry in each transaction, with customer, staff subject or service as actor |
| FR-029 | End of the records per recovery, legal hold of the application |
| FR-030 | Test client with two devices and the messages of the simulator |
| NFR-001 | Only local writes in most steps; provider calls and messages leave the request path |
| NFR-002 | Suspension checked in the database at each proof; step tokens live 5 minutes |
| NFR-003 | Liveness and both face matches run in parallel after the chip check |
| NFR-004 | Timer job every 10 seconds with claimed rows, on every instance |
| NFR-005 | One row per application for the device key and the passkey, by primary key |
| NFR-006 | References only in events; allow-lists; a search for the test identities |
| NFR-007 | Age of the oldest open case and decision time, by type of case, with the existing alert |
| NFR-008 | The objective of 99.5% of `identity` and `bff`, with the recovery operations as an indicator of their own |

## Risks and Trade-offs

| Topic | Consequence | Handling |
| --- | --- | --- |
| A dismissed objection removes the wait | PRD-005 FR-018 wants this so that objections cannot block a customer. An attacker who passed the checks could ask support to record an objection against the own recovery. Two reviewers who dismiss it then complete the recovery without 24 hours for the owner | Accepted for 0.3.0. The case shows who objected, when, and whether the wait had started. A call to the registered number proves nothing here, because this attacker may hold the SIM card, and the runbook says so. The rule is looked at again before a launch |
| Chip data can be copied | Signed hashes show that the data is genuine, not that the card is present. A copy of the chip data passes step 1 to 4 | Liveness and the onboarding selfie. Proof of the chip itself needs the mobile app and is a point for the launch |
| The holder of the SIM card can disturb | Each start from another device cancels the open recovery, and a suspension blocks the customer | Accepted in DEC-045 Q6 and PRD-005 FR-008. Limits per number and address, messages, and a review for every following recovery |
| `identity` gets larger | Credentials, tokens and a workflow in one service | Decided in DEC-045 Q4. Own packages and tables for the recovery; the replacement is the only shared code |
| 60 seconds for the checks | 12 s for the chip and 22 s for the vendor calls in parallel leave room; one after the other they would not | Measured in the load test |
| Two open accounts under one number | No recovery, and a suspension locks out both customers for good | Accepted for 0.3.0 and counted by a metric. See [Two accounts under one number](#two-accounts-under-one-number) |
| Result after the end | The key of a recovery that did not complete is deleted, so the new device cannot ask for its status once the token has expired | The messages tell the customer |
| Old chip format | A test client or app from before step 1 has to capture again | Released together in the local stack |
| Repeated message about the wait | The customer may get it more than once | Better than a wait that never starts. Approved in DEC-046 Q3 for this message only |

### Before a launch to real customers

[DEC-046](../../knowledge/decisions/DEC-046-credential-recovery-risks.md) adds two conditions to those of PRD-005:

1. A customer whose number has two open accounts can recover, or a second account under one number cannot open.
2. The owner decides again whether a dismissed objection removes the wait. A change needs a new PRD.

## Open Questions

None.
