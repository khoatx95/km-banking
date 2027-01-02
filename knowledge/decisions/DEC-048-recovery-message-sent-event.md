# DEC-048: How `message-sent` tells of a message about a recovery

## What

[SAD-005](../../docs/architecture/SAD-005-credential-recovery.md) gives the event `notification.message-sent.v1`
the recovery ID and the new message kinds, and says that no contract gets a new major version. The compatibility gate
rejects this: for a message that a service sends, a new `enum` value and a new property break the readers
([DEC-011](DEC-011-event-payload-checks.md) Q2). The two statements of SAD-005 cannot both be met
without a choice.

- Status: pending
- Conflict / relationship IDs: [STC-034](../standards/13-standard-conflicts.md#how)
- Opened: 2027-01-02
- Decided: not yet
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

- `identity` starts the 24 hours of a recovery with the first `message-sent` about the wait (PRD-005 FR-025), so it needs
  the recovery ID and the kind of the message.
- `scripts/check-api.sh` fails on the change. DEC-002 and DEC-011 allow a new major version, or a decided record that
  approves the exact change in `config/spectral/breaking-changes.json`.
- No service reads `notification.message-sent.v1` today. `identity` will be the first reader, in the same release.

## Where

`services/notification/api/asyncapi.yaml`, its outbox, and the consumer of `identity`. Until the decision,
`notification` sends the messages about credentials and publishes no `message-sent` for them.

## When

Before `identity` starts a wait, which is step 4 of the order of building in SAD-005.

## How

### Recommendation and question

**Q1. How does `notification` tell `identity` that a channel accepted the message about a wait?**

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). Approve this change of `message-sent.v1` | An entry in `config/spectral/breaking-changes.json` with both hashes; the event as SAD-005 describes it | One exception of the gate. No reader exists that it could break |
| B. A channel of its own for messages about credentials | `notification.security-message-sent.v1`; `message-sent.v1` stays | No exception, but the table of channels of SAD-005 no longer holds |
| C. A new major version | `notification.message-sent.v2` beside `v1` | No exception, against the statement of SAD-005 that no contract gets one, and two topics to maintain |

- Recommendation: A.

### User decision

None yet.

## Trade-offs

| Choice | Advantages | Disadvantages |
|---|---|---|
| A | Follows the approved architecture; one event for every message | An approved exception stays in the file of the gate |
| B | The gate stays without exception | One more topic and consumer; differs from SAD-005 |
| C | The usual way for a breaking change | Publishes each event twice or breaks the same readers later |

## Anti-patterns

Relaxing the payload rules of the gate, or adding the entry before the decision.

## Verification

`./scripts/check-api.sh` passes. `identity` has a test that a wait starts with the event about its message, and that
none starts without it.
