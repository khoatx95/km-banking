# application runbook

## Overview

`application` keeps the consent and customer data of each onboarding application
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)). Each change of the data is a new
encrypted version in its PostgreSQL database. It serves the onboarding services on
`https://application:8080`, inside the network only and publishes audit events.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-application-1`, `kbi-local-application-db-1`; the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_application-db-data`, `kbi-local_application-db-backups`, `kbi-local_application-certs`, `kbi-local_application-db-certs` |
| Outbox relay | Connector `application` in Kafka Connect, publishing `application.audit-recorded.v1`, `application.audit-checkpointed.v1` and `application.heartbeat.application` |
| Callers | The onboarding services, each with its own token of Keycloak realm `kbi`; staff with the role `operator` for the replay |

| Job | When (UTC) |
| --- | --- |
| Audit checkpoint | every minute |
| Erasure of ended applications | 02:30 |
| Clean-up of processed messages | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit:

```sh
python3 scripts/deliver-local.py application
```

Delivery provisions the certificates, the Kafka identity and its access rules and the database roles,
then starts the service and registers the connector. Stop with `docker stop kbi-local-application-1`;
the service finishes the request and event in hand within 20 seconds, and unread events stay in Kafka
for 7 days. `docker start kbi-local-application-1` resumes where it stopped.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py application /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-application-1`, one ECS JSON object per line. No line holds a value of
  customer data.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/application`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| Requests answer 503 | The database is unavailable, locked or out of connections | Check `kbi-local-application-db-1`; callers repeat with the same `Idempotency-Key` |
| Requests answer 500 and the log shows `EncryptionException` | A stored value cannot be decrypted | Check that `APPLICATION_DATA_KEY` and its version are the ones the rows were written with. A changed or moved ciphertext is a security incident |
| Requests answer 403 | The calling client is not in the allow-list of the operation | Compare the client of the token with `application.callers` |
| Events on a dead-letter topic `application.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py application /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | Audit events are not published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py application` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-application.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py application`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- A restored database needs the keys that wrote its rows. Losing `APPLICATION_DATA_KEY` makes the
  stored values unreadable for good.
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py application` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-application-db-1` run, then run `python3 scripts/backup.py application`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `APPLICATION_DB_RUNTIME_PASSWORD`, `APPLICATION_DB_RELAY_PASSWORD`, `APPLICATION_KAFKA_PASSWORD` | Delete the Keychain item and deliver again |
| `APPLICATION_DB_PASSWORD` | Set a new password on the role (`alter role application password ...`), store the same value in the Keychain item and deliver |
| `APPLICATION_DATA_KEY` | Keep the old key: configure it as `application.encryption.keys.[n]` and the new one with the next version, then deliver. Old values stay readable |
| `APPLICATION_FINGERPRINT_KEY` | A new key makes earlier idempotency keys conflict; change it only when no request is being repeated |
| Certificates | Issued again by every delivery from the local authority |
