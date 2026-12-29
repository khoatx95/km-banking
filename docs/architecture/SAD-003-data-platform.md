---
id: SAD-003
title: Onboarding Data Platform Architecture
prd: PRD-003
status: approved
owner: Repository owner
reviewers:
  - Repository owner (security review)
approvers:
  - Repository owner
approved_at: 2026-12-29
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-010
  - DEC-011
  - DEC-013
  - DEC-017
  - DEC-018
  - DEC-019
tags:
  - onboarding
  - audit
  - data-platform
---

# SAD-003: Onboarding Data Platform Architecture

## Overview

This document describes how the data platform meets [PRD-003](../prd/PRD-003-data-platform.md). It has two kinds
of content: rules that each onboarding service implements for itself, because services share no library, and
the design of the one new application, `audit`.

```mermaid
flowchart LR
  subgraph svc["Every service"]
    TX["Business transaction"] --> ST["State"]
    TX --> OB["Outbox: domain and audit events"]
    IN["Inbox"] --> TX
  end
  OB --> RL["Debezium connector of the service"]
  RL --> K["Kafka with one identity per service"]
  K --> IN
  K --> AUD["audit"]
  AUD --> CH["Hash chain in PostgreSQL"]
  AUD --> SG["Signed daily hash"]
  KMS["Key service"] --> SG
  KMS --> DOC["document"]
  DOC --> S3["Object store: ciphertext only"]
```

## Constraints

| Constraint | Source |
| --- | --- |
| One database per service with an owner role and a runtime role | [DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K9, K26 |
| TLS, one SCRAM identity per service, access rules per topic | [DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md) Q1 |
| Envelope encryption in `document`, one data key per application | DEC-017 Q2 |
| Record periods | DEC-017 Q3 |
| CloudEvents, JSON Schema, no schema registry | [DEC-010](../../knowledge/decisions/DEC-010-event-contracts-and-broker.md), [DEC-011](../../knowledge/decisions/DEC-011-event-payload-checks.md) |
| Keycloak tokens, Debezium relay, signature volume, backups for 35 days | [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md) Q1 to Q4, Q6 |
| Key service product chosen with the `document` service | DEC-017, conditions |

## Building Blocks

| Part | Technology | Interface that the design relies on |
| --- | --- | --- |
| Databases | PostgreSQL, one container per service | JDBC with TLS |
| Broker | Apache Kafka, one KRaft node | TLS and SCRAM, access rules |
| Relay | Debezium in one Kafka Connect process, one connector per service | Logical replication of PostgreSQL |
| Token issuer | Keycloak with its own database | OpenID Connect: issuer address, published keys, role claim |
| Object store | S3-compatible product, chosen with the `document` service | Put, get and delete of whole objects |
| Key service | Software key service in the local stack, HSM-backed later | Wrap, unwrap, sign, verify, new key version |
| `audit` | Spring Boot service | Search and legal hold REST contract, audit channels |

The object store and the key service are behind outbound ports. Their products can change without a change
in the domain.

### Parts of the audit service

| Part | Responsibility |
| --- | --- |
| Recorder | Consumes the audit channels and appends entries to the chain |
| Gap detector | Compares received sequence numbers with the checkpoints |
| Signer and verifier | Daily signature; daily verification of hashes and signatures |
| Search API | Cursor pagination for the auditor role; each search is audited |
| Legal hold API | Request by one compliance person, confirmation by another |
| Erasure monitor | Collects the confirmations of each erasure and reports missing ones |

## Contracts

### Topics

| Channel | Publisher | Readers |
| --- | --- | --- |
| Commands, results and `onboarding.status-changed.v1` | Owner in the name | Listed services; CRM, fraud and reporting read only `onboarding.status-changed.v1` |
| `<service>.audit-recorded.v1` | Each service | `audit` |
| `<service>.audit-checkpointed.v1` | Each service | `audit` |
| `audit.legal-hold-changed.v1` | `audit` | Every service with application data |
| `provisioning.account-closed.v1` | `provisioning` | Every service with application data |
| `<consumer>.<source-service>-<event-name>.v<major>.dlt` | The consumer | The consumer |

Each topic has 3 partitions, the application ID as key, and 7 days of retention. The service that owns a topic
declares it when it is delivered.

**Dead-letter names.** A consumer writes the dead letter, and a service may write only its own topics. The dead-letter
topic therefore carries the name of the consumer: `ekyc` moves a failed `onboarding.ekyc-requested.v1` to
`ekyc.onboarding-ekyc-requested.v1.dlt`. This keeps the naming rule of DEC-010 and gives two consumers of one channel separate
dead letters.

### Event fields

Each event has the CloudEvents attributes plus `applicationid`, `sequence` and `traceparent`. `sequence` counts per
topic and application. One counter for all topics of a service would show a gap to every consumer that reads
only one of them.

## Data

### Tables in every service

| Table | Purpose | Kept |
| --- | --- | --- |
| `outbox_event` | Serialized event, topic, key, sequence, creation time; rows are only inserted | 7 days; longer while the relay is behind |
| `inbox_event` | Event ID with a unique key, consumer name, processed time | 14 days |
| `event_sequence` | Last sequence per topic and application | As long as the application |
| `audit_sequence` | One counter for the audit events of the service | Always |
| `retention_state` | Application ID, end of period, legal hold | Until erasure |

The runtime role reads and writes rows only. In `audit` it has no permission to update or delete entries. A third role,
`<service>_relay`, may select from `outbox_event` and read the change log, and nothing else.

### Encryption of columns

Identity numbers, names, addresses and phone numbers are encrypted in `adapter.out.persistence` with AES-256-GCM. The
key belongs to the service, the ciphertext starts with the key version, and the application ID is authenticated
with it so that a value cannot be moved to another row. Equality search uses HMAC-SHA-256 with a second key. Keys
differ between services, so hashes from two databases cannot be compared.

### Files

`document` creates one data key per application, wraps it with the key service and stores only the wrapped key.
Each file has its own random nonce; application ID and file ID are authenticated with the content. A read decrypts
the whole file in memory, checks the authentication tag and the SHA-256 digest, and only then returns the
first byte. With at most 10 files of 10 MB open at the same time, this needs 100 MB.

Rotation creates a new version of the wrapping key and wraps the stored data keys again. The files do not change.

### Audit log

An entry has the fields of PRD-003 FR-016, the source service and its audit sequence, the position in the log, the
hash of the previous entry and its own hash. The own hash is the SHA-256 of the previous hash and the canonical
JSON form of the entry.

There is one chain. The recorder takes up to 500 events, locks the head of the chain, appends them and commits with the
inbox rows. The estimate below gives about 13 entries a second in the busiest hour, so one writer is enough.

The table is partitioned by month. Actors are staff or service identifiers without names.

| Estimate | Value |
| --- | --- |
| Entries for one application: status changes, checks, provider calls, reads, grants, messages | about 47 |
| Entries for 10,000 applications a day | about 470,000 a day |
| Time to reach the 500 million entries of NFR-005 | about 2.9 years |

These are design estimates, not measurements. The load test replaces the first one.

## Runtime View

### Publishing

1. The business transaction writes its state, takes the next sequence of the topic and application, and inserts the event.
   The row lock on the application keeps these numbers in commit order.
2. As its last statement it takes the next number of `audit_sequence`. The lock on this counter makes audit numbers free of
   gaps, and taking it last keeps it short.
3. The Debezium connector of the service reads committed inserts of `outbox_event` from the change log, in commit order. It
   writes the stored event unchanged to the topic named in the row, with the application ID as key, and waits for all
   acknowledgments. A rolled-back transaction never appears there.
4. The connector then confirms its position. After a crash it repeats the events since the last confirmed position, and the
   inbox of each consumer ignores them.
5. While Kafka is down, the change log is kept and requests continue. After Kafka returns, the connector continues
   where it stopped.

### Relay

All connectors run in one Kafka Connect process, but each one acts for one service only:

| Side | Identity | Access |
| --- | --- | --- |
| PostgreSQL | `<service>_relay` | A publication, created by a migration, that contains only inserts of `outbox_event` |
| Kafka | The SCRAM identity of the service | Its own topics, so the publisher stays provable |
| Kafka Connect itself | A separate SCRAM identity | Only the internal topics for positions, settings and state |

Connector settings name each secret but do not contain it, so the settings topic holds no password. The control
interface of Kafka Connect listens only inside its container, and only delivery uses it.

**Disk limit.** PostgreSQL keeps the change log until the connector confirms it. A stopped connector would therefore
fill the disk and stop the service. Each database limits the kept log. The limit has to hold at least 24 hours of
the measured load, as NFR-002 requires, and the alert comes at 50% of it. The audit checkpoint of each minute moves the
position forward in a database with little traffic.

**Lost position.** When the limit is passed, or after a restore, the replication slot is created again and the connector
sends every row still in `outbox_event` once more, in insertion order. No event is lost, because the daily cleanup of the
outbox stops while the relay is behind or its slot is missing. Consumers ignore the repeated events, because
the inbox keeps their IDs for 14 days.

### Consuming

1. Validate the envelope and payload against the AsyncAPI schema. A broken event goes to the dead-letter topic without a retry.
2. In one transaction, insert the event ID into the inbox and apply the effect. An existing ID ends the processing.
3. Retry a failure 3 times, after 1, 5 and 25 seconds, then move the event to the dead-letter topic and raise an alert.
4. An operator replays a dead letter through the consumer's own endpoint. It runs the same steps.

Later events of the same application continue after a dead letter
([PAT-020](../../knowledge/patterns/12-pattern-conflicts.md)). Commands are safe, because one step has one open command.
Consumers of the status channel apply only a higher sequence than the last one, so a replayed older status has no effect.

### Detecting a missing audit event

A gap between two numbers shows a lost event in the middle, but not a lost last event. Every service therefore
publishes its highest committed audit number each minute.

```mermaid
sequenceDiagram
  participant S as Service
  participant K as Kafka
  participant A as audit
  S->>K: audit 41
  S-xK: audit 42 is lost
  S->>K: checkpoint 42
  K->>A: audit 41, checkpoint 42
  A->>A: 42 is missing, wait 2 minutes
  A->>A: alert with service and number 42
```

This takes about 3 minutes, inside the limit of 5. A service without a checkpoint for 5 minutes raises another alert,
because then nothing can be said about its events.

### Retention and erasure

```mermaid
sequenceDiagram
  participant P as provisioning
  participant O as onboarding
  participant S as Every service
  participant A as audit
  O->>S: status-changed with a terminal status
  P->>S: account-closed with the closing date
  S->>S: store the end of the period
  A->>S: legal-hold-changed
  S->>S: daily job erases ended records without a hold
  S->>A: audit entry: erased
  A->>A: all services confirmed, or alert after 24 hours
```

- The period of an approved application starts when its account closes, years after onboarding. `provisioning` asks the core
  banking system for the state of each account once in 30 days and publishes the closing date. A late discovery does not
  shorten or extend the period, because the period starts at that date.
- A hold counts as placed when every service has confirmed it. Until then the legal hold API shows it as pending.
- Erasure removes column data physically. In `document` it deletes the wrapped data key first, then the files.

## Security

| Asset | Control |
| --- | --- |
| Database | Own container and internal network, two roles, TLS, encrypted columns |
| Topic | Write access by the prefix of the service name; read access by list; no automatic creation |
| CRM, fraud, reporting | Read-only identities for `onboarding.status-changed.v1` |
| Object store | One credential, held by `document`; TLS only; no public access |
| Wrapping and signing keys | Stay in the key service; `document` may wrap and unwrap, `audit` may sign and verify |
| Audit entries | Insert and select only; changes by an administrator break the chain or the signature |
| REST calls and staff roles | Keycloak tokens as in [SAD-001](SAD-001-onboarding-core.md#security) |
| Audit roles | Auditor searches; compliance handles holds. No role permits both, and `audit` refuses a token that carries both |
| Kafka Connect | Own container without a published port. It joins the network of each database, which no service may do |
| Volumes and backups | Encrypted with AES-256 |

A database administrator can rewrite the chain and compute new hashes, but cannot sign them.

**Signatures.** `audit` writes one file for each day to a volume that no other container mounts. The file holds the date,
the last position, its hash, the signature and the key version. The service only creates files and never opens one for
writing again. The verifier expects one signature for each day, so a removed file is found. The directory is part of
the daily backup. Storage is behind an outbound port, so a write-once store can replace the volume in a hosted environment.

## Failure Handling

| Failure | Effect | Reaction |
| --- | --- | --- |
| Kafka down for 24 hours | Events wait in the outbox and the change log | Alert on the distance between the log and the confirmed position; no request fails |
| Kafka Connect down | No service publishes; requests continue | Restart policy; alert after 2 minutes; continues at the confirmed position |
| One connector stops | Only its service stops publishing | Alert on the connector state and on the missing checkpoint |
| Replication slot lost | The connector cannot continue | New slot, then every row in the outbox is sent again |
| Keycloak down | Searches and holds stop when tokens expire; recording continues, because it uses Kafka | See [SAD-001](SAD-001-onboarding-core.md#failures-and-reactions) |
| `audit` down | Events wait in Kafka for up to 7 days | Alert at 24 hours, when new applications are stopped |
| Key service down | No upload, no read, no signature | HTTP 503 from `document`; commands stay open |
| Object store down | No upload or read | As above |
| Changed file | Tag or digest differs | Read refused, alert |
| Broken chain or signature | Evidence is in doubt | Alert with the first position; the recorder continues, so that no new evidence is lost |
| Service does not confirm an erasure | Data may remain | Alert after 24 hours with the service name |

## Deployment

The first publishing service changes the local stack: the broker gets TLS, SCRAM and access rules, and a local
certificate authority signs the server certificates. Kafka Connect and Keycloak join the stack, and each onboarding
database runs with `wal_level=logical`.

| Group | Containers | Estimated memory |
| --- | --- | --- |
| Services | 12 services at 512 MB | 6 GB |
| Databases | 12 at 256 MB | 3 GB |
| Existing infrastructure | Kafka, Jaeger, Prometheus, Mailpit, registry | 1.7 GB |
| New platform parts | Object store, key service | 0.5 GB |
| Relay and tokens | Kafka Connect at 1 GB, Keycloak at 750 MB with its database at 256 MB | 2 GB |
| Providers of [SAD-002](SAD-002-integration-adapters.md#deployment) | Fineract, yente, signature service, simulators | 5 to 6 GB |

The full stack needs about 18 to 19 GB by this estimate. Compose profiles start the providers only when they are
needed, and the simulators replace them otherwise.

### Backups

Every database, and with it the wrapped data keys, is backed up daily together with the object store, encrypted,
and restored in the drill of DEC-013 K26. A daily job deletes every backup older than 35 days, also when it is one of the
last 5 delivery backups, which `scripts/backup.py` keeps whatever their age today. A service without a successful
backup for 26 hours raises an alert, because after 35 days it would have none left. The object copy in
`scripts/object_storage.py` accepts one fixed key layout and has to learn the layout of `document`.

A dump contains no replication slot. A restore therefore ends with the steps for a lost position in
[Relay](#relay).

### Order

1. Certificate authority, broker access rules, Keycloak, Kafka Connect, `audit`, and the failure tests of the PRD.
2. Seven days of successful verification with test events, then a restore drill.
3. The services in the order of [SAD-001](SAD-001-onboarding-core.md#deployment).

## Requirement Coverage

| Requirement | How it is met |
| --- | --- |
| FR-001 | One container and network per database, with owner, runtime and relay roles; no service has a route or password to another database |
| FR-002 | Outbox in the business transaction; Debezium publishes in commit order |
| FR-003 | `inbox_event` in the transaction of the effect, kept for 14 days |
| FR-004 | AES-256-GCM columns and a keyed hash |
| FR-005 | Topics declared at delivery with key, name and 7 days; automatic creation stays off |
| FR-006 | AsyncAPI schemas, validated by each consumer |
| FR-007 | Payload schemas with references only; a policy test reads all schemas |
| FR-008 | `sequence` per topic and application |
| FR-009 | 3 retries, consumer-owned dead-letter topic, replay endpoint, alert |
| FR-010 | SCRAM identity per service, also used by its connector; write access by prefix, read access by list |
| FR-011 | Envelope encryption with a data key per application |
| FR-012 | One store credential, held by `document` |
| FR-013 | Tag and digest check before the first byte is returned |
| FR-014 | New wrapping key version every 365 days; data keys are wrapped again |
| FR-015 | Audit event through the same outbox and transaction |
| FR-016 | Audit payload schema with exactly these fields |
| FR-017 | Insert and select permissions only; no such operation in the contract |
| FR-018, FR-019 | Hash chain, daily signature in a volume of its own, daily verification |
| FR-020 | Gap-free audit sequence and a checkpoint each minute |
| FR-021 | Search API with cursor; each search writes an audit entry |
| FR-022, FR-023 | `retention_state`, daily job, key deletion, erasure monitor |
| FR-024 | Removal of whole month partitions by a separate role; the last signed hash of a removed partition stays as the start of the next |
| FR-025 | Daily encrypted backups with a limit of 35 days |
| FR-026 | Legal hold API with two people and `audit.legal-hold-changed.v1` |
| NFR-001 | The connector streams committed rows without a polling interval; recorder batches of at most 1 second |
| NFR-002 | Outbox rows and change log kept for at least 24 hours; alert at 50% of the log limit and on free disk space |
| NFR-003 | Not provable in the local stack; daily dumps do not reach 5 minutes, so a hosted environment needs continuous log archiving |
| NFR-004 | 22 TB a year is a target for a hosted store; the local stack measures the size per application |
| NFR-005 | Index on application ID and time in each month partition; load test with 500 million generated entries |
| NFR-006 | AES-256 for columns, files, volumes and backups; TLS for each connection |
| NFR-007 | Daily job, erasure monitor at 24 hours, backup limit of 35 days |
| NFR-008 | Restore drill at least every 90 days, with chain verification |

## Risks and Trade-offs

| Topic | Consequence | Handling |
| --- | --- | --- |
| Audit entries are removed in whole periods | One account that stays open keeps the entries of its whole month | Entries hold no personal data. Partitions are removed when the last application of the month has ended |
| 500 million entries come after about 3 years | Records are kept for 5 years, so the log grows beyond the tested size | Search uses one application in an index per partition; repeat the load test with the measured entry count |
| Counter for audit numbers | All transactions of one service wait for each other for a moment | It is the last statement; a load test at 50 requests a second checks it |
| Checking accounts every 30 days | 3.6 million accounts, a year of applications, need about 1.4 lookups a second | Inside the 20 calls a second of the adapter; an event from the core banking system would replace it |
| One Kafka Connect process | Its failure stops publishing for all services, and a break-in exposes 12 database passwords and 12 Kafka identities | Accepted in DEC-019 Q3. No published port, no secret in the settings, one identity per connector; events wait and are not lost |
| The relay role can read more than the outbox | PostgreSQL ties change log access to the `REPLICATION` attribute. A person with the password can read the changes of every table in that database | The connector uses only the outbox publication; physical replication is refused; identity data in columns is encrypted |
| Same mechanism in 12 services | Outbox, inbox and retention code is repeated, because services share no library | Same table layout and one set of rule-tagged integration tests per service |
| One machine | A failure of the machine can destroy data, backups and signatures together | Accepted for test data; hosting is a condition for real data |

## Open Questions

None.
