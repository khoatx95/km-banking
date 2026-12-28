---
id: PRD-003
title: Onboarding Data Platform
service: audit
status: approved
owner: Repository owner
reviewers:
  - Repository owner (security review)
approvers:
  - Repository owner
approved_at: 2026-12-28
target_release: 0.1.0
security_impact: true
data_classification: restricted
capabilities:
  - audit-logging
  - idempotency
audit:
  storage: database-and-ecs
  retention_days: 1827
  store_rate_limited: true
external_side_effects:
  - name: Domain and audit events
    protocol: kafka
    on_failure: transactional-outbox
related_decisions:
  - DEC-010
  - DEC-011
  - DEC-013
  - DEC-017
tags:
  - onboarding
  - audit
  - data-platform
---

# PRD-003: Onboarding Data Platform

## Overview

The data platform stores the state, events, images and evidence of the
[onboarding core](PRD-001-onboarding-core.md) and the
[integration adapters](PRD-002-integration-adapters.md). It has four parts:

| Part | Holds | Written by |
| --- | --- | --- |
| PostgreSQL | One database per service, each with its outbox | The owning service only |
| Kafka | Commands, results and domain events | Each service, on its own topics |
| Encrypted object store | ID images, selfies, signed terms | `document` only |
| Append-only audit log | Every check and decision | `audit` only |

The audit log is the only new application here, so this document belongs to the `audit` service. The
other parts are shared infrastructure, and their requirements bind every onboarding service.

Release 0.1.0 is for learning. It runs only in the local stack and holds no real customer data. A
hosting environment is not chosen yet, so targets that name a hosted environment are proven later.

```mermaid
flowchart LR
  subgraph service["Each onboarding service"]
    TX["One transaction"] --> ST["State tables"]
    TX --> OB["Outbox table"]
  end
  OB --> RL["Relay"]
  RL --> KD["Kafka: domain events"]
  RL --> KA["Kafka: audit events"]
  KD --> SUB["CRM, fraud, reporting"]
  KA --> AU["audit service"]
  AU --> LOG["Append-only audit log"]
  DOC["document service"] --> ENC["Encrypt with the application's data key"]
  ENC --> OBJ["Object store"]
  ENC --> KMS["KMS/HSM: wraps data keys"]
```

### Data placement

| Data | Place | Protection |
| --- | --- | --- |
| Identity number, name, address, phone number | `application` and `identity` databases | Column encryption; keyed hash for equality search |
| ID images, chip data, face images, signed terms | Object store | Encrypted with one data key per application |
| Scores, matches and decisions | Database of the service that made them | Access limited to that service |
| Audit entries | `audit` database | Codes and references only; no personal data values |
| Events | Kafka | Identifiers, status and reason codes only |

### Record periods

The periods are decided in
[DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md) Q3. Compliance confirms the
legal basis before any real customer data is stored.

| Record | Period |
| --- | --- |
| Approved application, with its files and audit entries | 1,827 days after the account is closed |
| Application rejected, or failed after a decision | 1,827 days after the decision |
| Draft that expired or was cancelled before a decision | 30 days; its audit entries hold no personal data and stay |
| Events in Kafka | 7 days |

## Problem Statement

Onboarding evidence has to stay complete, unchanged and confidential for years, while identity data
has to disappear when its period ends. Shared tables, events with personal data and editable logs
make both impossible: nobody can prove what happened, and nobody can find every copy to erase. An
event that is sent before or without its database change also leaves services in disagreement.

## Goals

- Keep every state change and its event consistent, without a transaction across services.
- Prove who or what made each check and decision, and detect any later change to that evidence.
- Keep identity images unreadable to anyone who has only the store or a backup.
- Erase one applicant's data everywhere when its period ends.
- Give CRM, fraud and reporting events that carry no identity data.

## Non-Goals

- A data warehouse, analytics models or reports.
- Changes inside the CRM, fraud and reporting systems.
- Event Sourcing; records of current state stay authoritative.
- A general log platform for application logs.
- Moving data from earlier onboarding systems.
- Choosing the hosting environment and its key service or HSM product.

## Functional Requirements

### PostgreSQL

- **FR-001**: Each service MUST have its own database, with an owner role for migrations and a runtime role that can only read and write data. No service MUST be able to connect to another service's database.
- **FR-002**: Each service MUST write its state change and outgoing events in one transaction, and a relay MUST publish them at least once in commit order for each application.
- **FR-003**: Each consumer MUST record the event ID in the same transaction as its effect and ignore an ID it already has. It MUST keep the IDs for 14 days, longer than the topic keeps events.
- **FR-004**: Services MUST encrypt identity numbers, names, addresses and phone numbers in columns, and MUST use a keyed hash for equality search.

### Kafka

- **FR-005**: Topics MUST be declared by their owning service with the name `<service>.<event-name>.v<major>`, use the application ID as key, and keep events for 7 days. Automatic topic creation MUST stay off.
- **FR-006**: Events MUST be CloudEvents with a payload schema in AsyncAPI, and consumers MUST validate each payload against it.
- **FR-007**: Events MUST NOT contain names, identity numbers, phone numbers, images, scores or watchlist results.
- **FR-008**: Each event MUST carry a sequence number per application, so that a consumer can detect a gap or an older event.
- **FR-009**: A consumer MUST retry a failed event 3 times and then move it to the `.dlt` topic. An operator MUST be able to replay it, and a waiting dead letter MUST raise an alert.
- **FR-010**: Every service MUST authenticate to Kafka over TLS with its own SCRAM identity, in the local stack too, and MUST be able to write only its own topics. CRM, fraud and reporting MUST be able only to read the domain topics they are listed for, and MUST request any further data from the owning service.

### Object store

- **FR-011**: `document` MUST encrypt each file before storing it, with a data key that belongs to one application and is wrapped by a key in the KMS/HSM. The wrapping key MUST NOT leave the KMS/HSM. The local stack MAY use a software key service with the same interface.
- **FR-012**: Only `document` MUST have access to the store. The store MUST refuse public access and unencrypted connections.
- **FR-013**: `document` MUST compare the SHA-256 digest on every read, and MUST refuse a file that does not match and raise an alert.
- **FR-014**: The wrapping key MUST be rotated every 365 days without encrypting the files again.

### Audit log

- **FR-015**: Every service MUST write an audit event in the same transaction as each check, decision, status change, provider call and access to identity data.
- **FR-016**: An audit entry MUST contain the event ID, time, actor, action, application ID, outcome, reason codes, rule or model version and trace ID. It MUST NOT contain personal data values.
- **FR-017**: `audit` MUST only add entries. Its runtime role MUST NOT have permission to update or delete them, and it MUST offer no operation that does.
- **FR-018**: `audit` MUST link each entry to the previous one with a hash. Every 24 hours it MUST sign the latest hash with a KMS/HSM key and store the signature outside its database.
- **FR-019**: `audit` MUST verify the hashes and signatures every 24 hours and raise an alert at the first difference.
- **FR-020**: `audit` MUST detect a missing sequence number from any service within 5 minutes and raise an alert.
- **FR-021**: `audit` MUST let people with the auditor role search by application, actor, action and time with cursor pagination, and MUST audit each search. The auditor role MUST NOT permit a change to a legal hold.

### Retention, erasure and recovery

- **FR-022**: Each service MUST erase records when their configured period ends, and MUST keep records that are under a legal hold. The periods are those in the table above.
- **FR-023**: Erasing an application MUST destroy its data key and remove its column data in every service, and MUST write an audit entry with the services that confirmed it.
- **FR-024**: Expired audit entries MUST be removed only in whole periods by a separate role, and the signature of each removed period MUST be kept so that later entries can still be verified.
- **FR-025**: Databases, wrapped data keys and the object store MUST have encrypted backups. Backups MUST expire after 35 days so that erased data does not return.
- **FR-026**: `audit` MUST let people with the compliance role place or lift a legal hold on an application. One person MUST request the change with a reason and another MUST confirm it; HTTP 403 MUST be returned when the same person attempts both. `audit` MUST record each request and confirmation, and MUST publish the change as an event to every service.

## Non-Functional Requirements

- **NFR-001**: At least 95% of events MUST reach Kafka within 2 seconds of their commit, and audit entries MUST be searchable within 60 seconds at p95.
- **NFR-002**: The number of lost events MUST be 0 when Kafka is unavailable for up to 24 hours, and services MUST continue to accept requests during that time.
- **NFR-003**: In a hosted environment, recovery MUST lose at most 5 minutes of data and take at most 60 minutes.
- **NFR-004**: The platform MUST hold 10,000 applications per day at 6 MB of files each, which is about 60 GB per day and 22 TB per year.
- **NFR-005**: An audit search for one application MUST respond within 500 ms at p95 with 500 million stored entries.
- **NFR-006**: Data at rest MUST be encrypted with AES-256 and data in transit with TLS 1.2 or later.
- **NFR-007**: Erasure MUST complete in every service within 24 hours of the end of the period, and in backups within 35 days.
- **NFR-008**: A restore of every database MUST be tested at least once every 90 days, including the check of audit hashes.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-004): A connection with one service's credentials to another service's database fails, the runtime role cannot change a table, and a database dump shows no readable identity number.
- **AC-002** (Refs: FR-002, FR-008, NFR-002): Kafka is stopped for 24 hours under load. After it returns, every committed event arrives in order for each application, with no gap in the sequence numbers.
- **AC-003** (Refs: FR-003): Delivering each event twice leaves the same state and the same number of audit entries as delivering it once.
- **AC-004** (Refs: FR-005, FR-006): A message for an undeclared topic is refused, and a payload that breaks its schema goes to the `.dlt` topic without an effect.
- **AC-005** (Refs: FR-007, FR-016): A check of every event and audit schema finds no field for a name, identity number, phone number, image or score.
- **AC-006** (Refs: FR-009): An event that fails 3 times moves to the `.dlt` topic, raises an alert, and completes after an operator replays it.
- **AC-007** (Refs: FR-010): `risk` is refused when it writes to a topic of `review`, and the reporting system is refused when it writes to any topic.
- **AC-008** (Refs: FR-011, FR-012, NFR-006): A file read directly from the store cannot be opened as an image, and access with any identity except that of `document` fails.
- **AC-009** (Refs: FR-013): Changing 1 byte of a stored file makes its next read fail and raises an alert.
- **AC-010** (Refs: FR-014): After the wrapping key is rotated, older files can still be read and no stored file has changed.
- **AC-011** (Refs: FR-015): Rolling back a decision leaves no audit event, and committing it leaves exactly 1.
- **AC-012** (Refs: FR-017, FR-018, FR-019): The runtime role is refused an update and a deletion. A change made by a database administrator is reported by the next verification.
- **AC-013** (Refs: FR-020): An audit event removed before delivery raises an alert within 5 minutes with the service and sequence number.
- **AC-014** (Refs: FR-021, NFR-005): An auditor finds all entries of one application within 500 ms, a user without the role gets HTTP 403, and the search has its own audit entry.
- **AC-015** (Refs: FR-022, FR-023, NFR-007): With a fixed clock, a record is kept 1 day before its period ends and erased 1 day after. A record under a legal hold is kept, and an erased image cannot be read from the store.
- **AC-016** (Refs: FR-024): After one period of audit entries is removed, verification of the remaining entries succeeds.
- **AC-017** (Refs: FR-025, NFR-008): A restore drill in the local stack passes the audit hash check and does not restore data that was erased more than 35 days before.
- **AC-018** (Refs: NFR-001, NFR-004): A load test at 1,000 applications in one hour meets the event and audit time targets, and the measured size of files for each application is reported against the 6 MB assumption.
- **AC-019** (Refs: NFR-003): Before a launch to real customers, a restore drill in the hosted environment loses at most 5 minutes of data and ends within 60 minutes.
- **AC-020** (Refs: FR-021, FR-026): A person who confirms their own legal hold request gets HTTP 403, and so does an auditor who requests one. After a second person confirms, the retention job keeps the application's records in every service.

```gherkin
Feature: Audit log

  Scenario: A changed entry is detected
    Given an audit log with a signed hash from yesterday
    When a database administrator changes the outcome of one entry
    Then the next verification reports the changed entry
    And an alert is raised

  Scenario: An erased application cannot be read
    Given an application whose record period ended
    When the retention job runs
    Then its data key no longer exists
    And its images cannot be decrypted from the store
    And an audit entry records the erasure
```

## Rollout and Metrics

The platform goes live before the first onboarding service:

1. Declare the databases, topics and access rules in the local stack and run the failure tests.
2. Start `audit` and send it test events until verification has passed for 7 days in a row.
3. Run a restore drill in the local stack, then allow the first service to store test data.

Real customer data MUST NOT be stored until the conditions in
[PRD-001](PRD-001-onboarding-core.md#rollout-and-metrics) are met and AC-019 has passed.

Search is controlled by the `audit.features.search-enabled` feature flag. Recording has no flag,
because a service without audit evidence MUST NOT process applications. As a rollback, deploy the
previous `audit` release: events stay in Kafka for 7 days and are processed when it starts. Stop new
applications through the orchestrator's flag in PRD-001 if recording falls more than 24 hours behind.

Track these metrics:

- `kbi.audit.entries.recorded` and `kbi.audit.entries.delay`, by source service;
- `kbi.audit.sequence.gaps`, which alerts above 0;
- `kbi.audit.verification.failures`, which alerts above 0;
- `kbi.audit.erasure.overdue`, which alerts above 0.

## Open Questions

None.
