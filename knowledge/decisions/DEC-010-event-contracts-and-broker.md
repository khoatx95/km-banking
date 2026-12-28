# DEC-010: Event contracts and the local Kafka broker

## What

The event contract format, the channel and event names, and the broker of the local stack.

- Status: decided
- Conflict / relationship IDs: [STC-008](../standards/13-standard-conflicts.md#how) (payload
  encoding)
- Opened: 2026-12-07
- Decided: 2026-12-07
- Decision maker: repository owner (user)
- Supersedes / superseded by: Q5 is replaced by
  [DEC-017](DEC-017-onboarding-data-protection.md) Q1, which takes effect in the local stack with the
  first publishing service

The record keeps its question numbers (Q4, Q5 and Q7), which configuration and documents cite.
Its other questions concerned only an application that is not in this repository.

## Why

Publishing or consuming events needs a choice of envelope, payload schema format, channel and event
names, and broker before the messaging standards can be checked.

## Where

- `services/<name>/api/asyncapi.yaml` of every service that publishes or consumes events.
- `config/spectral/ruleset.yaml` (naming rules).
- `deploy/local` (the broker of the local stack and of the throwaway test stack).

## When

For every service that publishes or consumes events. Broker authentication is revisited when a
publishing service or a hosted environment exists.

## How

### User decision

On 2026-12-07 the user answered yes to the following:

- **Q4, contracts and names:** events are CloudEvents 1.0 in structured JSON mode, with a JSON
  Schema payload described in an AsyncAPI 3.0 contract, without a schema registry. A channel is
  named `<service>.<event-name>.v<major>` and an event type
  `com.kbi.<service>.<event-name>.v<major>` (STD-MSG-04, STD-MSG-05); dead-letter topics add
  `.dlt`. A breaking payload change needs a new major version of the topic.
- **Q5, broker access:** the broker is reachable only inside the local stack, without
  authentication, until a hosted environment exists.
- **Q7, broker:** Apache Kafka (KRaft, single node, the `apache/kafka` image pinned by digest) in
  the local stack and in Testcontainers, used through Spring for Apache Kafka.

## Trade-offs

| Choice | Benefits | Costs and risks |
|---|---|---|
| CloudEvents with JSON Schema | Standard envelope, readable payloads, no registry | Compatibility needs the repository's own check ([DEC-011](DEC-011-event-payload-checks.md)) |
| Broker without authentication | Simple local setup | Anyone on the internal network can publish |
| Apache Kafka in the local stack | Services run against the production broker | About 1 GB more memory |

## Anti-patterns

- Creating topics automatically in the broker.
- Changing a payload incompatibly without a new major channel version.
- Exposing the unauthenticated broker outside the local stack.

## Verification

- AsyncAPI contracts pass Spectral, with the rules `kbi-channel-naming` and `kbi-event-naming`
  (`scripts/test-api.py`).
- `deploy/local/compose.yaml` passes the compose policy and publishes the broker on `127.0.0.1`
  only.
