# DEC-047: Implementation choices of the credential recovery

## What

Choices that building release 0.3.0 needs and that
[PRD-005](../../docs/prd/PRD-005-credential-recovery.md) and
[SAD-005](../../docs/architecture/SAD-005-credential-recovery.md) leave open.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2027-01-02
- Decided: 2027-01-02
- Decision maker: chosen by Claude while building, under the user's instruction of 2027-01-02 to build 0.3.0
- Supersedes / superseded by: supersedes the `CHIP` file of [DEC-030](DEC-030-ekyc-choices.md) and closes its gap on
  FR-023

## Why

SAD-005 says that the `CHIP` file holds the security object and the unchanged bytes of each data group, and that `ekyc`
compares their hashes with the signed ones. It does not say how the file is encoded, what the synthetic data groups of
the local stack hold, or which reason codes a failed check has.

## Where

`services/integration/`, `services/ekyc/`, `services/review/`, `services/identity/`, `services/application/`, `services/notification/`, `services/document/`,
the provider simulator and the test client.

## When

Release 0.3.0 in the local stack, with synthetic data. The content of the data groups and of the security object must be
decided again when the mobile app reads a real card.

## How

### Recommendation and questions

No question was open for the user. The tables hold what Claude chose; the user can change any of them.

### Chip data

| Topic | Choice | Reason |
|---|---|---|
| `CHIP` file | JSON with `securityObject` (Base64) and `dataGroups`, an object from the group number to the Base64 of its bytes | SAD-005 Chip data |
| Data groups read | Group 2 holds the bytes of the portrait file, group 13 the JSON with the card and personal data that the file held before | Both are enough for the checks. A real card encodes them as the national specification says |
| Signed hashes | `integration` returns `hashAlgorithm` and `dataGroups` with each `number` and `hash` in hexadecimal, on the existing chip verification | One call; the contract only gains fields |
| Synthetic security object | Base64 of JSON with `hashAlgorithm` and `dataGroups`; the simulator returns its content and checks no signature | No test certificate authority is needed to exercise `ekyc` |
| Algorithms | SHA-256, SHA-384 and SHA-512. Any other one counts as not authentic | SHA-1 is weak |
| File without data groups | Counts as a missing capture | SAD-005 |
| A chip that is not authentic or was changed | Nothing of the file is used: no further provider call, no customer data and no scores | SAD-005: data only from groups that passed |
| Reason codes | `chip-not-authentic`, `chip-data-changed` (a group that differs, is unsigned or is missing), `portrait-not-from-chip` | The app can ask for the right capture |
| Identity shown to reviewers | `review` reads group 13, and the older file as it was | Cases opened before the change stay readable |

### Suspension and authentication

| Topic | Choice | Reason |
|---|---|---|
| Reason codes of support | `LOST_DEVICE`, `STOLEN_DEVICE`, `SIM_LOST`, `SUSPECTED_FRAUD`, `CUSTOMER_REQUEST` | PRD-005 FR-002 asks for a code and names none. A closed list holds no free text |
| Answer to a customer's suspension | HTTP 204; HTTP 404 with `NO_ACCOUNT` when the number has no open account | The same code as a start (SAD-005 Starting) |
| A suspended application | Challenge, step token and authentication challenge answer HTTP 404, as for a disabled binding | Nothing tells a caller why |
| `identity.credentials-suspended.v1` | Only `cause`, and only when a suspension of that cause is newly opened | A repeat must not send the message again |
| Support search without an account | Audit entry without an application ID | Trying numbers stays visible |
| Signature counter of a passkey | Must increase, unless the authenticator always reports 0 | WebAuthn; synced passkeys report 0 |

The realm role `support` and its page are part of a later step, so until then no person can call the operation.

### Consent to a recovery

| Topic | Choice | Reason |
|---|---|---|
| Operation | `application` takes it on its own path, `recovery-consents`, from `identity` only | The caller decides the purpose, so no caller can record the other one |
| Reading | The list of consents holds those of onboarding only | A new `purpose` value in that response breaks its readers, and SAD-005 adds no major version. The audit log shows each recovery consent |

### Messages of a recovery

| Topic | Choice | Reason |
|---|---|---|
| Push target of the new device | `PUT /v1/recoveries/{recoveryId}/push-target` with the recovery token; one told after `COMPLETED` applies at once | The token names no application, so the path names the recovery |
| Statuses that are told | The first `STARTED`, `WAITING`, `COMPLETED`, `REJECTED`, `CANCELLED` | FR-024 names these; a return to `STARTED` for another capture is not a new start |
| Messages about credentials | SMS is planned at once, and a receipt drops none | FR-024: all channels at once, without waiting |
| A wait that nobody accepted | Each round is a new message; a job looks every minute and counts each one it repeats, which raises `RecoveryWaitNotTold` | `integration` answers a known reference with the stored outcome |
| The event `message-sent` | Not published for a message about credentials until [DEC-048](DEC-048-recovery-message-sent-event.md) is decided | The new kinds break the contract as it is |
| The recovery row of `notification` | Deleted with the application; its push target is deleted when the recovery ends | It holds only the status after the end |

### Files of a recovery

| Topic | Choice | Reason |
|---|---|---|
| Paths | `PUT` and `GET /v1/recoveries/{recoveryId}/files` | The recovery token names no application |
| Question to `identity` | `GET /v1/recoveries/{recoveryId}`, answering the application ID, status and whether the consent is recorded | SAD-005 names the operation; `identity` adds it with the recovery itself |
| Lists | The list of an application does not hold captures of a recovery | Its readers take the newest file of each kind as that of onboarding |
| Readers | Grants as for other files | Only `ekyc` and `review` may issue one |
| Overdue erasure | A gauge counted every minute, which raises `RecoveryErasureOverdue` a day after the end of the 30 days | A counter of the daily job would say nothing when the job does not run |

### Check of a recovery

| Topic | Choice | Reason |
|---|---|---|
| Policy | Version `2027-01-1` adds `recovery` with a pass and a review limit for each face match; liveness uses the attack limits of the file. The approver of the shipped values is this record: they are for test data only | SAD-005 asks for the section; the bank has approved no threshold |
| Selfie of the onboarding | The newest `SELFIE` file of the application. Without it the match with it has not passed | FR-013 asks for all three |
| Identity number | Read from the customer data of `application`. While it cannot be read no result is published | FR-012; a fault of `ekyc` or `application` must not fail a customer |
| Calls | The second face match has the reference of the command with `:onboarding` | `integration` answers a known reference with its stored result |
| Result | `ekyc.recovery-checked.v1` holds the command, recovery, outcome and check IDs, and no reason code | FR-014; `identity` decides from the outcome |
| Check by ID | `type` is `ONBOARDING` or `RECOVERY`; the thresholds shown are those of the match with the chip | SAD-005 asks for the type and the two scores |
| Counter | Per recovery, apart from that of the application; it goes on after a request for information | FR-014 |

### Review of a recovery

| Topic | Choice | Reason |
|---|---|---|
| Command | `identity.recovery-review-requested.v1` with the command, recovery and check IDs, the reason codes and, if there is one, the objection: `CUSTOMER` or `SUPPORT`, its time, whether the wait had started, and who at support recorded it | SAD-005 asks that the case shows who objected and when |
| Files | The newest selfie of the recovery, listed as `RECOVERY_SELFIE`, and that of the onboarding. No other file and no identity | FR-018 names the two selfies |
| Priority, reasons, due time | As for other cases; the reasons are those of the command | NFR-007 has one alert for a case older than 4 working hours |
| Replacing a case | A newer command, or the end of the recovery, closes the case that waits. A command about an ended recovery opens none | SAD-005 An objection; events of two topics can arrive in either order |
| Status of onboarding | Closes no case about a recovery | The application of a recovery has long ended |
| Decision | `review.recovery-decided.v1` with the reason codes of the other cases | SAD-005 keeps it from the consumers that open accounts |

### Recovery in identity

| Topic | Choice | Reason |
|---|---|---|
| State machine | A table of status and event in `domain`; the check results, warning signs, objection and confirmation are stored and turned into one event | SAD-005 From the results to a status |
| Replacement | One local transaction that a timer row makes due: revoke, write the new key and passkey, end every suspension, status, audit and events | FR-020; a stop at any write leaves the earlier set and the timer |
| Replaced credentials | A keyed hash of each; a replaced device key can be bound to no application, and a replaced passkey cannot be registered | FR-020 |
| New passkey | Stored apart from the one in force, with a random user handle and a challenge of the recovery | An authenticator must not overwrite the earlier passkey |
| Text that a device signs | `CONFIRM:` or `OBJECT:`, the recovery ID and the challenge; the token challenge is signed as its bytes | A signature for one use cannot serve the other |
| Application ID | Named to the new device only once the recovery is `COMPLETED` | FR-007 |
| Reasons shown | `CAPTURE_AGAIN`, `UNDER_REVIEW` or `IDENTITY_NOT_CONFIRMED` | FR-014 and AC-012: no response names a check or a sign |
| Same verification | May suspend and then start one recovery within its 30 minutes | FR-001 and FR-005 set no order |
| Support objection | `DONE` also when no recovery is open, `NO_ACCOUNT` otherwise, each with an audit entry | FR-002: the answer holds no customer data |
| Objection during review | The case is asked for again with the objection; a later objection is recorded and changes nothing | FR-018: repeated objections must not block the customer |
| Flag off | A start answers 503 and a due replacement waits | PRD-005 Rollout |
| Unanswered commands | Sent again after 1, 2, 4 ... minutes, then hourly, until the answer or the end of the step | SAD-005 Retries |
| Start of the wait | `identity` has the use case; the event that calls it is pending | [DEC-048](DEC-048-recovery-message-sent-event.md) |

### The API of the app

| Topic | Choice | Reason |
|---|---|---|
| Consent text | Its own operation, `GET /v1/recovery-consent-text`, not a fifth entry of `/consent-texts` | The contract of that list closes its purposes, and SAD-005 adds no major version |
| Journey switched off | Also served: the code for a recovery or suspension and its confirmation, the suspension, the challenge and the objection of an earlier device | SAD-005 names the code, the suspension and the objection. The challenge is part of the objection, and `bff` does not read its purpose from the body |
| Journey switched off | Confirmation with an earlier device and authentication stay off | SAD-005 does not name them, and a refused one harms nobody |

### Support and the console

| Topic | Choice | Reason |
|---|---|---|
| Answer | The page is answered from the form that was sent, not after a redirect | The outcome would otherwise be in an address that anyone can write; a reload sends the same request again, which changes nothing but the audit |
| Reason of an objection | None; the audit names the person and the action | The operation of `identity` takes the number alone |
| Roles | The runbook asks not to give one person `support` and `reviewer`; nothing enforces it | Two reviewers still decide, and who recorded the objection is shown on the case |
| Realm role | Delivery creates the roles of `realm.json` that the running realm lacks | A realm is imported once; SAD-005 asks that delivery applies the role |

### The test client and the load test

- The test client runs as the old and as a new phone of one customer (`recovery.mjs`), and `test-journey.py
  --recovery` runs it against the whole stack. It carries the attacks of PRD-005 AC-009 and AC-010.
- The provider simulator compares synthetic faces by the names their images carry, so that a face that
  matches the chip portrait and not the onboarding selfie can be told apart. It proves the wiring of the
  comparisons, not the quality of a real face match.
- The 24-hour wait is not run to its end: the journey sees the wait begin and leaves it by an objection and
  a cancellation. Its end is tested in `identity` with an injected clock, and its start waits for DEC-048.
- The load test replaces 50 phones in its hour: half are confirmed on the old phone and complete, half reach
  the wait.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | A changed field or portrait under a genuine security object is seen | The synthetic encoding differs from a real card, so the app and a real provider need their own parsing | PRD-001 FR-023, PRD-005 FR-011 for the local stack |
| Encode real ICAO 9303 structures now | Closer to a card | The Vietnamese group 13 has no public specification here, and no app produces either form | Would add code that nothing real can verify |

## Anti-patterns

- Reading a field from a data group before its hash has matched.
- Treating the synthetic security object as proof of anything: it is not signed.
- Launching with real cards without the parsing of their data groups and a real signature check.

## Verification

- `./mvnw --batch-mode verify` in `services/ekyc` tests a changed number, name and portrait, a missing group, a swapped
  portrait file and a file without data groups.
- The same in `services/integration` and `services/review` tests the returned hashes and both file forms.
- `./mvnw --batch-mode verify` in `services/ekyc` also tests the recovery check: a reissued card, another identity number,
  another face, a missing capture, a provider that is down and the erasure after 30 days.
- `./mvnw --batch-mode verify` in `services/review` also tests the case of a recovery: both selfies and no other file, the
  two-person rule, the replacement by an objection, the end of the recovery and the erasure after 30 days.
- `node --test` in `tools/test-client` tests the files that the test client uploads.
- `./mvnw --batch-mode verify` in `services/identity` tests that suspended credentials get no challenge, token or
  authentication, that support learns no customer data and that only both keys are accepted.
- The same tests the recovery flows, and stops the database connection at each write of the replacement.
- `python3 scripts/test-journey.py --recovery` replaces a phone through the gateway and runs the attacks.
- `python3 scripts/test-load.py` judges PRD-005 NFR-001, NFR-003 and NFR-008 with 50 recoveries (AC-022).
