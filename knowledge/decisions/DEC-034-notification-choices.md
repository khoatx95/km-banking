# DEC-034: Implementation choices of the notification service

## What

Choices that building the `notification` service needed and that
[PRD-001](../../docs/prd/PRD-001-onboarding-core.md) and
[SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) leave open.

- Status: decided
- Conflict / relationship IDs: PAT-016 (Retry / Circuit Breaker), PAT-021 (Timeout / Retry)
- Opened: 2026-12-30
- Decided: 2026-12-30
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none. [DEC-046](DEC-046-credential-recovery-risks.md) Q3 makes one exception to the rule on
  unknown outcomes, for the message about the wait of a recovery

## Why

PRD-001 FR-038 and FR-039 say when a message is sent and what it must not hold. SAD-001 names a
receipt resource, a 5-minute timer row and then the SMS. They do not say which statuses need the
customer, what the texts are, how often a channel is tried, or how the app says where push messages
go.

## Where

`services/notification/`, `deploy/local/compose.yaml`, `scripts/deliver-local.py`, the C4 model and
the duplication settings of SonarQube.

## When

Release 0.1.0 of `notification`. Revisit when the bank supplies the wording and the push, SMS and
email providers are chosen.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its
suggestion and to record the decisions. The tables hold what Claude chose.

### What is sent

| Topic | Choice | Reason |
|---|---|---|
| Customer action | `SIGNING_PENDING`, and `DRAFT` when the application was in another status before | The customer must sign, or give something again; the first draft was just started by the customer |
| Terminal statuses | `COMPLETED`, `REJECTED`, `EXPIRED`, `CANCELLED`, `FAILED` | FR-038 |
| Texts | Fixed English title and body for each kind, without any variable | FR-039 and AC-023 hold by construction; the wording is a placeholder for the bank's, in the languages it needs |
| Channels | Push at once; SMS after 5 minutes unless the app confirmed the message; email only for a terminal status | FR-038, AC-028 |
| SMS and a failed push | The SMS is due 5 minutes after the change whatever happened to the push | One rule; a push that was not sent is never confirmed |
| Newer status | The number of the status event decides; an older one changes nothing | Deliveries can be out of order |

### Tries

| Topic | Choice | Reason |
|---|---|---|
| Tries | At most 3 for each channel, 1 minute apart | A message is useful for a short time |
| Repeated after | No answer, or unavailable; push also after an unknown outcome | A second push notification harms little; an SMS or email of unknown outcome is not sent again |
| Never repeated | Sent, declined or refused, and a channel without a device token, number or email address | Nothing would change |
| Reference | The message ID at every try and channel | `integration` answers a repeated reference with the stored outcome (PRD-002), so a try that was not recorded does not send twice |
| Claiming | A try is taken for 2 minutes, at most 5 at a time, sent outside any transaction and recorded in another one | 5 tries of 20 s each at most end before the claim does |
| Failure | Recorded and audited; the application and its status are not touched | FR-039, AC-023 |
| Calls | 5 s for `identity` and `application`, 15 s for `integration`; one breaker for each service and for each channel: opens at 50% failures of the last 20 calls (at least 10), for 10 s | A failing push provider must not stop SMS and email |

### API and data

| Topic | Choice | Reason |
|---|---|---|
| Push target | `PUT /v1/applications/{applicationId}/push-target`, an addition to the REST table of SAD-001 | No other requirement says how `notification` learns where to push |
| Receipt | `POST /v1/applications/{applicationId}/messages/{messageId}/receipt` | SAD-001 |
| Callers | The app through the BFF, with the step token of the application | The app has no other credential before an account exists (SAD-001 Trust zones) |
| Contacts | The verified number from `identity` and the email address from `application`, read for each try and never stored | Data minimisation |
| Stored data | Status, message kind, tries, device token; erased with the application | PRD-003 FR-022 |
| Audit | One entry for each try that reached a channel: channel, kind and outcome | NFR-007 |
| Copied platform code | Listed in `sonar.cpd.exclusions` | DEC-013 K5 allows no shared library |

### Pattern relationships

| Relationship | Choice |
|---|---|
| PAT-016 Retry / Circuit Breaker | The retry is outside the breaker and never in place: a try that the open breaker refuses is one of the 3, and the next one is 1 minute later, after the breaker lets calls through again |
| PAT-021 Timeout / Retry | A call has one attempt with its time limit. A send that timed out is repeated with the same reference, which `integration` answers once. A consumed event has four attempts with pauses of 1, 5 and 25 s for faults of the consumer itself |

```pattern-decision
{"service": "notification", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "notification", "relationship": "PAT-021"}
```

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| Providers | Push, SMS and email are simulated behind `integration` |
| Wording | English placeholders; no other language and no template management |
| Receipt after the end | Once `identity` disabled the credential of an ended application the app may not get a step token, so it cannot confirm and one SMS follows |
| Device token | The app and the BFF must register it; without one there is no push message, only the SMS |
| Many due messages | One instance sends one call at a time; the load test of AC-024 has not run |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the tables.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Fixed texts | No personal data can reach a message | No name or amount in a message | FR-039 |
| Templates with variables | Friendlier messages | Each variable is a way to leak | FR-039 weakly |
| Contacts read for each try | Nothing to erase or keep current | A try fails while the owner is down | FR-038 |
| Contacts copied from events | Sends while the owner is down | A second copy of personal data | Data minimisation unmet |

## Anti-patterns

- Putting a value of the application into a text.
- Letting a failed message change or block the application.
- Sending an SMS or email again after an unknown outcome.
- One breaker for all channels.

## Verification

- `./mvnw --batch-mode verify` in `services/notification` runs the unit tests of the sending rules
  and the integration tests of the messages, the channels and their failures.
- `python3 scripts/test-deployed.py notification --all` tests the image in a throwaway stack.
- `./scripts/check-policies.sh` checks that the relationships above are cited by `architecture.json`.
