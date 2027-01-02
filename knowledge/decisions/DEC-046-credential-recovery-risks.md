# DEC-046: Accepted risks of the credential recovery and a repeated message

## What

Three choices from the review of [SAD-005](../../docs/architecture/SAD-005-credential-recovery.md): what happens to two
accounts under one phone number, whether a dismissed objection may remove the wait, and whether one message may be
sent again after an unknown outcome.

- Status: decided
- Conflict / relationship IDs: [PAT-017](../patterns/12-pattern-conflicts.md) (Q3)
- Opened: 2027-01-02
- Decided: 2027-01-02
- Decision maker: user
- Supersedes / superseded by: none. Q3 is an exception to [DEC-034](DEC-034-notification-choices.md), which stays in force

## Why

On 2027-01-02 the user asked for the questions to answer before the approval of SAD-005. Checking its text against the
code and the decisions gave these facts:

- `identity` has one customer per phone number. `onboarding` refuses a second application only while the first one is
  open, and `screening` compares identity numbers only. A person who gets a number that the telco has reassigned can
  therefore open a second account under it, without a review. SAD-005 said that screening prevents this.
- SAD-005 refuses a recovery for such a number, and only a recovery ends a suspension
  ([DEC-045](DEC-045-credential-recovery-choices.md) Q6). A suspension then locks out both customers for good.
- PRD-005 FR-018 completes a recovery at once when two reviewers dismiss an objection. An attacker who passed the
  checks can cause such an objection through support. A call to the registered number does not uncover this attacker,
  who may hold the SIM card.
- DEC-034 never repeats an SMS or email with an unknown outcome. PRD-005 FR-025 starts the 24 hours only when a channel
  has accepted the message about the wait. With unknown outcomes only, the wait would never start.

## Where

`identity`, `notification`, `review` and the runbook for recovery cases, for the recovery of PRD-005.

## When

Release 0.3.0 in the local stack, with synthetic data. Q1 and Q2 must be decided again before a launch to real
customers, besides the conditions of PRD-001 and PRD-005. Revisit Q3 when a provider can report the outcome of an
earlier send.

## How

### Recommendation and questions

**Q1. What happens to a customer whose number has two open accounts?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). Document it, solve it before a launch | The text of SAD-005 | A suspended customer has no way back in 0.3.0 |
| B. Let the ID card decide | The recovery covers the account whose identity number matches the chip | No lockout. Start, messages, suspension and checks need a new design |
| C. Prevent a second account | `onboarding` refuses a number that has an open account | Simple. Needs a new PRD and turns away the new holder of a reassigned number |
| D. As it was written | Nothing | The lockout and its cause stay hidden |

**Q2. May a dismissed objection remove the 24 hours?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). Accept for 0.3.0 | SAD-005 names the weakness and the new look before a launch | An attacker who passed the checks and misleads two reviewers takes away the time of the owner |
| B. Keep the 24 hours | A new PRD that supersedes PRD-005 | Closes the gap. Only the first objection counts, so nobody blocks a customer without an end. A genuine customer may wait a day longer |
| C. As it was written | Nothing | The runbook is the only protection, and its call to the customer can reach the attacker |

**Q3. May the message about the wait be sent again after an unknown outcome?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). Yes, this message only | Each hour while the status is `WAITING`, until a channel has accepted it | The customer may get it more than once |
| B. Never | DEC-034 without an exception | No duplicates. The wait may never start, and the customer has to cancel |
| C. At most 3 more rounds | A limit | Few duplicates. The wait may still never start |

### User decision

On 2027-01-02 the user chose option A, the recommended one, for each of the three questions. They gave no further reasons.

- **Q1 and Q2:** the risk is accepted for release 0.3.0 only. Both are conditions for a launch.
- **Q3:** the exception covers the message about the wait of a recovery in `WAITING`, and no other message.
  Each round uses a new message reference, because `integration` answers a known one with the stored outcome.

These answers do not approve SAD-005. The user asked to see the final text first.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A for all three | SAD-005 and PRD-005 keep their design; the risks are visible | Two open points before a launch; a repeated message | PRD-005 as approved |
| Q1 B or C | No customer without a way back | A new design, or a new PRD | PRD-005 or PRD-001 is extended |
| Q2 B | The owner always has 24 hours | A new PRD; a longer wait for some customers | PRD-005 FR-018 changes |
| Q3 B or C | Fewer duplicates | A recovery that cannot end | PRD-005 FR-025 is met, but the customer is stuck |

## Anti-patterns

- Launching with real customers on the strength of Q1 or Q2.
- Repeating any other SMS or email after an unknown outcome because of Q3.
- Dismissing an objection because the person at the registered number says so.
- Reading the answers above as the approval of SAD-005.

## Verification

- The tests of `notification` have to show that the message about the wait is repeated after an unknown outcome, stops
  when the status changes, and that other messages are not repeated. Nothing is built yet, so none has run.
- The tests of `identity` have to show `NO_ACCOUNT` and the metric for a number with two open accounts.
- `python3 scripts/check-sad.py` and `python3 scripts/check-docs.py` check the documents.
