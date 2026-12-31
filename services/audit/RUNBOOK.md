# audit runbook

## Overview

`audit` keeps the platform's audit log ([SAD-003](../../docs/architecture/SAD-003-data-platform.md)).
It consumes every service's audit events from Kafka, appends them to one hash chain in its
PostgreSQL database, signs the last hash of each day with a key in OpenBao, verifies the chain each
day and serves the staff API on `https://audit:8080`, inside the network only.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-audit-1`, `kbi-local-audit-db-1`; the shared Kafka, Kafka Connect, Keycloak and OpenBao ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_audit-db-data`, `kbi-local_audit-db-backups`, `kbi-local_audit-signatures`, `kbi-local_audit-certs`, `kbi-local_audit-db-certs` |
| Outbox relay | Connector `audit` in Kafka Connect, publishing `audit.legal-hold-changed.v1` and `audit.heartbeat.audit` |
| Callers | Staff with the realm role `auditor`, `compliance` or `operator` in Keycloak realm `kbi` |

| Job | When (UTC) |
| --- | --- |
| Gap detection | every 30 seconds |
| Signing of the day | 23:40, retried at :55 of each hour, and at start |
| Verification of chain and signatures | 01:10 |
| Removal of ended months | 02:30 |
| Clean-up of processed messages | 03:00 |
| Erasure monitor | every 15 minutes |

## Start and stop

Deliver, or deliver again, from a clean commit:

```sh
python3 scripts/deliver-local.py audit
```

Delivery provisions the certificates, the Kafka identity and its access rules, the key and role in
OpenBao and the database roles, then starts the service and registers the connector. Stop with
`docker stop kbi-local-audit-1`; the service finishes the event it is recording within 20 seconds,
and unread events stay in Kafka for 7 days. `docker start kbi-local-audit-1` resumes where it
stopped. After a restart of the `bao` container, OpenBao unseals itself from its configuration.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py audit /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-audit-1`, one ECS JSON object per line.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/audit`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- The evidence checks are entries of the log itself: `chain-verified` with outcome `PASSED` or
  `FAILED` once a day. Nobody is notified of an alert: read the log and Prometheus.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| `the audit log failed verification` | An entry, a signature or a day is missing or changed | Treat it as a security incident. Keep the service running, so that events are still recorded, copy the database (`scripts/backup.py audit`) and the signature volume, and compare the reported position with the last good backup |
| `the chain could not be signed` | OpenBao is unreachable or refuses the login | Check `docker logs kbi-local-bao-1`; signing is retried hourly. A day without a signature fails the next verification |
| `audit event missing: service X number N` | Event `N` of service `X` did not arrive within its window | Look in the source's outbox and connector, then in `audit.X-audit-recorded.v1.dlt` |
| `no audit checkpoint from X for 5 minutes` | The source or its relay is stopped | Expected for a service that is not delivered; otherwise check that service and its connector |
| `erasure of application ... is overdue` | A service did not confirm an erasure in time | Check the named services |
| `UNKNOWN_TOPIC_OR_PARTITION` warnings | A source service is not delivered, so its topic does not exist | None; the consumer finds the topic within 5 minutes of its creation |
| Events on a dead-letter topic | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py audit /v1/dead-letter-replays --method POST`. Dead letters stay 7 days; those of `*.audit-checkpointed.v1` are not replayed, the next checkpoint replaces them |
| The restore drill reports `the restored log failed its check` | The backup holds a changed or missing entry, or a signature differs from it | Treat it as a security incident, as for a failed verification; keep the backup volume |
| Staff API answers 503 | The database is unavailable, locked or out of connections | Check `kbi-local-audit-db-1`; recording resumes from Kafka by itself |
| A confirmed hold is not published | The connector is stopped | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it; beyond that the slot is lost and the connector has to be recreated |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py audit` as a LaunchAgent (log `~/Library/Logs/kbi-backup-audit.log`).
  A backup is deleted after 35 days. The restore drill is `python3 scripts/restore-drill.py audit`;
  it also checks the hash chain and signatures of the restored copy. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py audit` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-audit-db-1` run, then run `python3 scripts/backup.py audit`. After 35 days
  without one, no backup is left.
- Each backup also copies the new daily signature files into `files/` of the volume
  `kbi-local_audit-db-backups`, never over a copy. To put back a lost signature file, copy it from
  there into `kbi-local_audit-signatures`, owned by user 65532.
- A restored database that is older than the newest signature fails verification with
  `signed entries are missing`. That is correct: entries recorded after the backup are gone. The
  sources' topics keep their events for 7 days; with the service stopped, move the consumer group
  `audit` back to the time of the backup (`kafka-consumer-groups.sh --reset-offsets --to-datetime`)
  to record them again. Record the incident and keep both volumes.
- A lost OpenBao volume loses the signing key: old signatures can no longer be verified.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data. The
search API has the flag `AUDIT_FEATURES_SEARCH_ENABLED`, which delivery sets in `SERVICES` of
[scripts/deliver-local.py](../../scripts/deliver-local.py).

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `AUDIT_DB_RUNTIME_PASSWORD`, `AUDIT_DB_RETENTION_PASSWORD`, `AUDIT_DB_RELAY_PASSWORD`, `AUDIT_KAFKA_PASSWORD` | Delete the Keychain item and deliver again |
| `AUDIT_DB_PASSWORD` | Set a new password on the role (`alter role audit password ...`), store the same value in the Keychain item and deliver |
| `AUDIT_KEY_SERVICE_SECRET_ID` | Delete the Keychain item and deliver again. The old secret ID stays valid until it is destroyed (`auth/approle/role/audit/secret-id/destroy`, as below) |
| Signing key `audit-signing` | `bao write -f transit/keys/audit-signing/rotate`, as below. Signatures name their key version, so earlier days still verify. Never delete an old version |
| Certificates | Issued again by every delivery from the local authority |

OpenBao has no root token. Its changes are made with the provisioner's login, in
`docker exec -it kbi-local-bao-1 sh`; the secret ID is the Keychain item
`kbi-local/BAO_PROVISIONER_SECRET_ID`, typed on standard input:

```sh
export BAO_ADDR=https://127.0.0.1:8200 BAO_CACERT=/openbao/config/ca.pem HOME=/tmp
export BAO_TOKEN=$(bao write -field=token auth/approle/login role_id=provisioner secret_id=-)
```

Actions of the roles are recorded in the log itself; do not change rows of `audit_entry` by hand,
because every change after the fact fails verification.
