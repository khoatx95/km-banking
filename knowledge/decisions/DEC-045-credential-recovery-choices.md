# DEC-045: Proof, wait, review and owner of a credential recovery

## What

Six choices that [PRD-005](../../docs/prd/PRD-005-credential-recovery.md) needs: what proves that the person
is the customer, how long the new credentials wait, which recoveries people decide, which service runs
the recovery, whether an approved review keeps the wait, and how a block by support ends.

- Status: decided
- Conflict / relationship IDs: [PAT-003](../patterns/12-pattern-conflicts.md),
  [PC-009](../principles/12-principle-conflicts.md), [PC-015](../principles/12-principle-conflicts.md) (Q4)
- Opened: 2027-01-02
- Decided: 2027-01-02
- Decision maker: user
- Supersedes / superseded by: none. Q4 answers the review that
  [DEC-016](DEC-016-onboarding-service-architecture.md) asks for when a second long-running workflow appears

## Why

[PRD-001](../../docs/prd/PRD-001-onboarding-core.md#rollout-and-metrics) forbids real customers until a document
covers a lost device or passkey. On 2027-01-02 the user asked for a draft of it.

Facts on 2027-01-02:

- The passkey is the only credential (PRD-001 FR-019). A recovery that is weaker than the passkey becomes the
  way around it.
- The holder of the SIM card gets every one-time password. A stolen phone holds the SIM card.
- `integration` verifies the security object of the chip, but nobody compares the hashes of the chip fields with
  it ([DEC-030](DEC-030-ekyc-choices.md)). The app also uploads the portrait. A match of the selfie with that
  portrait alone therefore proves little.
- `document` keeps the onboarding selfie until 1,827 days after the account is closed
  ([DEC-017](DEC-017-onboarding-data-protection.md) Q3), so a comparison with it is possible.
- No transfer exists in the system yet, so nothing can limit amounts after a recovery.

Not confirmed: Circular 50/2024/TT-NHNN of the State Bank of Vietnam, amended by Circular 77/2025/TT-NHNN, sets
rules for online banking, and banks report a biometric check after a change of device. Only secondary sources
were read. Compliance has to check the current texts before a launch.

## Where

`identity`, `ekyc`, `review`, `document`, `notification`, `integration`, `bff` and `console`, for customers with an
open account.

## When

Release 0.3.0 in the local stack. Revisit Q2 when transfers exist, because a limit on amounts can then replace a
part of the wait. Revisit Q1 when the mobile app can prove the integrity of a device.

## How

### Recommendation and questions

**Q1. What proves that the person is the customer?**

| Option | What the customer does | Consequence |
|---|---|---|
| A (recommended). The full check in every situation | One-time password, chip of the ID card, live selfie matched with the chip and with the onboarding selfie | One path to build and test. A customer who only changes the phone also needs the ID card |
| B. Lighter with an earlier credential | With the old device or passkey: one-time password and a confirmation there. Without: as A | Less work for a planned change. Whoever holds the unlocked old phone can move the account |
| C. One-time password and support call | Answers questions of a support person | Nothing to capture. A SIM card and some personal data are enough to take over an account |

**Q2. How long do the new credentials wait after a passed check?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). 24 hours, none with an earlier credential | The old credentials are blocked at once; the owner can object during the wait | The owner has a day to notice. A customer who lost the phone has no access for a day |
| B. No wait | The new credentials work at once | Best for the customer. An attacker who passes the check is in before the owner reads the message |
| C. 72 hours, none with an earlier credential | As A, longer | Covers a weekend. Three days without access lead to support calls |

**Q3. Which recoveries do two reviewers decide?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). Those with a warning sign | An unclear check, no confirmed SIM owner, an objection, a second device or repeated tries. After a launch, every recovery for 4 weeks | People look where a doubt exists. An attack without a warning sign meets only the automated checks and the wait |
| B. Every recovery | All wait for two people | Strongest control. Up to 8 working hours more, and staff for every lost phone |
| C. None | A warning sign rejects | No staff. Real customers with a poor picture have no way back |

**Q4. Which service runs the recovery?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). `identity` | A second state machine as in DEC-016 Q1, in the service that owns the credentials | Old and new credentials change in one local transaction, with no compensation. `identity` gets larger, and `ekyc` and `review` accept commands from a second sender |
| B. `onboarding` | A second workflow beside the first | Timers and commands exist already. The service that opens accounts then also handles open accounts, and the replacement needs a command to `identity` |
| C. A new service `recovery` | A sixteenth service with its own database | Clear separation. One more service to build, run and keep, and the same command to `identity` |

**Q5. What happens when two reviewers approve a recovery that the old device confirmed?**

The draft contradicted itself: FR-016 had no wait, and the state machine always had one.

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). Complete at once | A transition from `IN_REVIEW` to `COMPLETED` | Follows FR-016. The old device and two people have confirmed |
| B. Always wait 24 hours | An exception in FR-016 | A warning sign keeps the wait, even after an approval |

**Q6. How does a block that support set by phone number end?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). Only by a completed recovery | Nothing | A stolen phone is blocked without the SIM card, and a thief cannot undo it. A false call forces the customer through a recovery with the wait |
| B. After 72 hours, unless the customer confirms it | FR-004 | Limits false calls. A thief may regain access when the customer does nothing |
| C. Support cannot block | FR-002 is removed | No false calls. Without the SIM card, the customer cannot block |

Under every option of Q1 that uses the chip, the comparison of the chip hashes is required (PRD-005 FR-011). It
closes the gap of DEC-030 and needs a new operation of `integration`.

### User decision

On 2027-01-02 the user chose option A, the recommended one, for each of the six questions. They gave no further reasons.

What follows from the answers:

- **Q1 to Q4, Q6:** the requirements of PRD-005 stay as drafted.
- **Q5:** PRD-005 gets the transition `review-approved-with-earlier-credential`, a sentence in FR-016, and AC-024.
- **Q6:** the user accepts that a person who knows only the phone number can have a customer blocked. The block
  ends with a recovery, which then has the 24-hour wait, because the earlier credentials are suspended.

These answers do not approve PRD-005. The user asked to read the final text first.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A for all six | Recovery needs the card, the face and the number; the owner can object; one transaction | A day without access; a larger `identity`; dependence on the quality of the face match | PRD-005 as drafted |
| Q1 B or Q2 B | Less effort for the customer | A stolen unlocked phone, or a fooled face match, is enough | PRD-005 FR-013 or FR-016 changes |
| Q3 B | Two people see every case | Cost and delay grow with the number of customers | PRD-005 FR-015 changes |
| Q4 B or C | `identity` stays small | A replacement across services needs a repeatable command and a compensation | PRD-005 FR-020 changes |
| Q5 B | A second look for every recovery with a warning sign | A day without access although the old device confirmed | PRD-005 FR-016 changes |
| Q6 B or C | A false call does less harm | A stolen phone is blocked for less time, or later | PRD-005 FR-002 or FR-004 changes |

## Anti-patterns

- Taking a one-time password as proof of identity.
- Letting a staff member activate a credential after a phone call.
- Matching the selfie only with a portrait that the same caller uploaded.
- Sending the message about a recovery only to the new device.
- Reading the answers above as the approval of PRD-005.

## Verification

- PRD-005 AC-001 to AC-024 describe the tests. Nothing is built yet, so none has run.
- `python3 scripts/check-prd.py` and `python3 scripts/check-docs.py` check the documents.
