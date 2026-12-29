# DEC-019: Onboarding platform choices

## What

Six choices that the architecture documents of the onboarding PRDs need and that no earlier record makes:
service identity, staff tokens, the outbox relay, the place of audit signatures, a change of device during
onboarding, and the age of backups.

- Status: decided
- Conflict / relationship IDs: [PC-042](../principles/12-principle-conflicts.md),
  [PC-043](../principles/12-principle-conflicts.md) (Q1), [STC-047](../standards/13-standard-conflicts.md#how),
  [STC-048](../standards/13-standard-conflicts.md#how) (Q2), [PAT-030](../patterns/12-pattern-conflicts.md) (Q3),
  [PC-041](../principles/12-principle-conflicts.md) (Q4), [PC-065](../principles/12-principle-conflicts.md) (Q5),
  [STC-026](../standards/13-standard-conflicts.md#how), [STC-064](../standards/13-standard-conflicts.md#how) (Q6)
- Opened: 2026-12-28
- Decided: 2026-12-29
- Decision maker: repository owner (user)
- Supersedes / superseded by: adds exceptions to
  [DEC-013](DEC-013-factory-rules.md#rules) K9, K11 Q13e and K26 for onboarding services only

## Why

Confirmed requirements that lead to the questions:

- **Q1:** `integration` accepts a call only from the services listed for that operation (PRD-002 FR-009), and
  data in transit uses TLS 1.2 or later (PRD-003 NFR-006). No record says how a service proves who it is over REST.
- **Q2:** reviewers, operators, auditors and compliance need roles (PRD-001 FR-033, PRD-003 FR-021 and FR-026).
  The review console is outside the PRDs, and no document names an issuer of staff tokens.
- **Q3:** a relay publishes the outbox at least once, in commit order for each application (PRD-003 FR-002).
- **Q4:** the daily audit signature is stored outside the audit database (PRD-003 FR-018), and only `document` may
  access the object store (FR-012). So the existing store cannot hold it.
- **Q5:** a customer can continue later (PRD-001 goals), the phone number leads to the open application (FR-001),
  and each step needs the bound device (FR-017). Nothing says what happens on another device before the account
  is open. The holder of a taken-over phone number would be in the same position.
- **Q6:** delivery keeps the last 5 backups whatever their age (DEC-013 K26 Q2). A service without a delivery for
  35 days would keep a backup longer than PRD-003 FR-025 permits.

The architecture documents could not be approved before this record was decided
([DEC-018](DEC-018-architecture-documents-for-prds.md)).

## Where

- [SAD-001](../../docs/architecture/SAD-001-onboarding-core.md) (Q1, Q2, Q5),
  [SAD-002](../../docs/architecture/SAD-002-integration-adapters.md) (Q1) and
  [SAD-003](../../docs/architecture/SAD-003-data-platform.md) (Q1 to Q4, Q6).
- `deploy/local/compose.yaml`, `scripts/deliver-local.py` and `scripts/backup.py` when the choices are implemented.

## When

Release 0.1.0 in the local stack. Revisit Q1, Q2 and Q4 when a hosting environment is chosen.

## How

### Recommendation and question

**Q1. How do services prove their identity to each other over REST?**

- **A: mutual TLS with one certificate per service from a local certificate authority (recommended).** One mechanism
  gives encryption and identity. The authority is needed for Kafka in any case (DEC-017 Q1). Certificates have to
  be issued and renewed by the delivery script.
- **B: TLS, plus a signed token per service.** Works through proxies. It adds a token issuer and keys for 12 services.
- **C: network separation only.** No work. It proves nothing about the caller, so FR-009 is not met.

**Q2. Who issues the tokens of staff?**

- **A: Keycloak in the local stack, used through OpenID Connect (recommended).** Services depend only on the issuer address
  and the role claim, so a bank's own provider can replace it. It adds a container with about 750 MB.
- **B: the `identity` service.** No new component. Customer and staff accounts would share one service, and password or
  second-factor handling for staff would be own code.

**Q3. How does the relay read the outbox?**

- **A: polling by a job in each service (recommended).** One active job per service, chosen with a database lock, reads
  unpublished rows. No new component. It adds a delay of up to 500 ms and a small constant load.
- **B: change data capture with Debezium.** Lower delay. It adds Kafka Connect, a replication slot in 12 databases
  that fills the disk when the connector stops, and one component with read access to every database.

**Q4. Where are the daily audit signatures stored?**

- **A: append-only files in a volume that only `audit` mounts, behind an outbound port (recommended for the local
  stack).** No new component. An administrator of the machine can delete a file, but cannot forge a signature, and the
  verifier reports a missing day.
- **B: a second object store with write-once retention.** The usual choice for a hosted environment. It adds a
  container that protects little while everything runs on one machine.

**Q5. What happens when a customer continues an open application on another device?**

- **A: start again (recommended).** After the one-time password the app says only that an application is open. The
  customer can cancel it and start a new one. No captured data is shown on the new device.
- **B: bind the new device.** The customer keeps the data. Whoever controls the phone number gets access to it.
- **C: refuse.** Safest for the data. The customer waits up to 30 days, until the draft expires.

**Q6. How long are backups of onboarding services kept?**

- **A: daily backups, deleted after 35 days, and the last 5 delivery backups only while they are younger (recommended).**
  Meets PRD-003. A service with no backup for 35 days would have none left, so a missing daily backup raises an alert.
- **B: keep the last 5 whatever their age.** Meets K26 as it is. Erased data can come back after 35 days, so PRD-003 is
  not met.

Question: do you accept option A for Q1 to Q6?

### User decision

On 2026-12-29 the user decided each question. The last column says where the answer differs from the
recommendation.

| Question | Decision | Recommended |
|---|---|---|
| Q1 | B: TLS and a signed token per service | No, A was recommended |
| Q1, issuer | Keycloak issues the service tokens too; each service is one client | Yes |
| Q2 | A: Keycloak in the local stack, used through OpenID Connect | Yes |
| Q3 | B: change data capture with Debezium | No, A was recommended |
| Q3, isolation | One shared Kafka Connect process with one connector per service | Yes, for option B |
| Q4 | A: append-only files in a volume that only `audit` mounts | Yes |
| Q5 | A: start again | Yes |
| Q6 | A: daily backups for 35 days; the last 5 delivery backups only while they are younger | Yes |

No further rationale was given. For the isolation of Debezium the user was told that a break-in into the shared
process exposes all 12 pairs of credentials.

### Effect on earlier decisions

These changes hold for onboarding services only. The earlier rules stay in effect for everything else.

- **[DEC-013](DEC-013-factory-rules.md#rules) K9:** Kafka Connect may also reach each onboarding database, with a
  role of its own. No service may reach the database of another one.
- **DEC-013 K26 Q1:** each onboarding database has a third role, `<service>_relay`, next to the owner and runtime roles.
- **DEC-013 K26 Q2:** a backup is deleted after 35 days, even when it is one of the last 5.
- **DEC-013 K11 Q13e:** OpenID Connect waited for a browser client. The review console is that client.
- **[DEC-017](DEC-017-onboarding-data-protection.md) Q1 stays as it is:** each connector writes to Kafka with the
  identity of its service, not with one shared identity.

### Limit of the relay role

Reading the change log of PostgreSQL needs a role with the `REPLICATION` attribute. That attribute is wider than the
outbox: a person who holds the password can choose another output plugin and read the changes of every table in that
database. The connector itself reads only the outbox. Encrypted columns stay encrypted in the change log.
The user accepted this wider access on 2026-12-29 with the approval of SAD-003.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 A: mutual TLS | Encryption and identity together | Certificate issue and renewal | PRD-002 FR-009, PRD-003 NFR-006 |
| Q1 B: signed tokens | Independent of the connection | Issuer and keys to run | Same |
| Q1 C: network only | No work | Caller is not proven | FR-009 unmet |
| Q2 A: Keycloak | Standard protocol, replaceable | One more container | Staff roles |
| Q2 B: `identity` | No new component | Own code for staff authentication | Staff roles |
| Q3 A: polling | No new component | Up to 500 ms delay | PRD-003 FR-002, NFR-001 |
| Q3 B: Debezium | Lower delay | Kafka Connect and replication slots | Same |
| Q4 A: volume | No new component | Same machine as the database | PRD-003 FR-018 |
| Q4 B: write-once store | Deletion is refused | One more container | PRD-003 FR-018 |
| Q5 A: start again | No data exposed | Customer enters data again | PRD-001 FR-001, FR-009, FR-012 |
| Q5 B: bind new device | Convenient | Data exposed after a phone number is taken over | FR-012 weakened |
| Q5 C: refuse | No data exposed | Customer is blocked for up to 30 days | Goal of continuing unmet |
| Q6 A: age limit | Erased data does not return | Needs a schedule and an alert | PRD-003 FR-025, NFR-007 |
| Q6 B: last 5 | No change | Erased data can return | FR-025 unmet |

## Anti-patterns

- Accepting a service token without checking its audience, so that a receiver could use it at another service.
- Writing to Kafka with one shared connector identity, which hides the publisher.
- Turning off certificate checks between services to make the local stack start.
- Letting the auditor and compliance roles share one account.

## Verification

- `python3 scripts/check-docs.py` checks this record and its index row.
- `python3 scripts/check-sad.py` checks that the architecture documents have no open question before approval.
- When the choices are implemented, add new Maven groups to `config/conftest/policy/dependencies.rego`, the relay role
  and network to `config/conftest/policy/compose.rego`, and test each choice:
  - a call without a token, with an expired token, with a token for another audience and from an unlisted service;
  - a staff account without the role, and an account with both the auditor and the compliance role;
  - a rolled-back event, a restart of Kafka Connect, a lost replication slot and duplicates (PAT-030);
  - a connector that writes to a topic of another service, and a relay role that selects from another table;
  - a removed signature, a second device, and a backup that is 36 days old.
