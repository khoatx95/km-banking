# DEC-043: Reuse of a phone verification

## What

Whether a confirmed phone verification may start an application again after it has already started one.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2027-01-01
- Decided: 2027-01-01
- Decision maker: user
- Supersedes / superseded by: none

## Why

The penetration test found it. [SAD-001](../../docs/architecture/SAD-001-onboarding-core.md#another-device) lets a
customer who verified the phone number on another device cancel the open application and start again. It does not
say how long a verification counts for that, or how often.

Facts on 2027-01-01:

- A one-time password expires after 3 minutes. The verification that it confirms has no limit of its own: it
  counts until `identity` deletes the row, about a day after it was created.
- Whoever has the ID of a confirmed verification can cancel the customer's application and start one on another
  device, without a new code. The test did so with an ID that had already started an application.
- The ID is random and goes only to the app that asked for the code, over TLS. An attacker has to read it from the
  customer's device or a backup of it. They do not get the earlier application or its data, and the customer is
  told of the cancellation.

## Where

`identity` (phone verification), `onboarding` (start of an application) and the app's start step.

## When

Before a launch to real customers. Review it with the document on a lost device or passkey that PRD-001 requires.

## How

### Recommendation and questions

**Q1. When does a confirmed verification stop counting?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). Once it has started an application, and after 30 minutes | `onboarding` refuses a replacement with a verification that has started an application; `identity` refuses one that was confirmed more than 30 minutes ago | Another device always needs a new code. A customer who waits longer before the start asks for a new one |
| B. After 30 minutes only | Only the limit in `identity` | Simpler. Within the 30 minutes the ID can still cancel the application |
| C. As it is | The attack is recorded as accepted | No work. For about a day the ID works like the code itself |

### User decision

On 2027-01-01, asked whether to go with option A for DEC-043 and for all three questions of DEC-042 and then
open a pull request to `dev`, the user answered "Go ahead for all with your suggestion".

- Option A: a confirmed verification stops counting once it has started an application, and 30 minutes after
  the code was confirmed in any case.
- `identity` answers 409 for a confirmation older than 30 minutes. `onboarding` starts no second application with
  a used verification, on the same device or another. A repeat of the start that made an application still
  returns that application. Both refusals are `PHONE_NOT_VERIFIED`, so no API contract changes.

## Trade-offs

A short life costs some customers a second code, and codes are limited to 5 for a number in an hour. A long life
makes an ID that was never meant as a secret work as one.

## Anti-patterns

Treating a random ID as proof of who the caller is. Refusing the same device that repeats its start after a lost
answer.

## Verification

The tests of `identity` and `onboarding`, and `python3 scripts/test-penetration.py` with its attack
"another device that replaces the application with the used verification".
