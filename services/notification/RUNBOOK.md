# notification runbook

## Overview

`notification` sends push, SMS and email messages about applications
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)), with its own PostgreSQL database.
It serves `notification` on `https://notification:8080`, inside the network only.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-notification-1`, `kbi-local-notification-db-1`; `identity`, `application`, `integration`, and the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_notification-db-data`, `kbi-local_notification-db-backups`, `kbi-local_notification-certs`, `kbi-local_notification-db-certs` |
| Outbox relay | Connector `notification` in Kafka Connect, publishing `notification.*` |
| Callers | The app through the BFF with a step token (push target, receipt) or a recovery token (push target of the new device); staff with the role `operator` (dead letters); the work arrives as events |

| Job | When (UTC) |
| --- | --- |
| Dispatch of due messages | every 2 seconds |
| Repeat of a wait that no channel accepted | every minute |
| Audit checkpoint | every minute |
| Erasure of ended applications | 02:30 |
| Clean-up of processed messages | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit, after `identity`, `application` and `integration`:

```sh
python3 scripts/deliver-local.py notification
```

Delivery provisions the certificates, the Kafka identity and its access rules, the Keycloak client and
its audiences and the database roles, then starts the service and registers the connector. Stop with
`docker stop kbi-local-notification-1`; the service finishes the request and event in hand within 20
seconds, and unread events stay in Kafka for 7 days.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py notification /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-notification-1`, one ECS JSON object per line. No line holds a number, an
  address, a device token or other customer data.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/notification`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- notification metrics: `kbi.notification.tries` by `channel` and `result`, `.dead.letters`,
  `.erasures`, `.waits.unreached`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| `tries` with `result="UNAVAILABLE"` rises on one channel | `integration` or the provider of that channel fails, or its circuit breaker is open | Check them; each channel is tried 3 times and then left |
| `result="UNAVAILABLE"` rises on SMS and email only | The number or address cannot be read from `identity` or `application` | Check them |
| `result="UNKNOWN_OUTCOME"` | The provider may have sent the message | Look at the operation in `integration`; SMS and email are not sent again |
| `result="NO_TARGET"` | No device token, number or email address for the application | Nothing; the other channels are sent |
| Events on a dead-letter topic `notification.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py notification /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| Alert `RecoveryWaitNotTold` | No channel accepted the message about the wait of a recovery for an hour, so the wait has not started | Check `integration` and the providers. The message is sent again each hour; the customer can still cancel the recovery |
| The connector is stopped | No result and no audit event is published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py notification` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-notification.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py notification`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py notification` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-notification-db-1` run, then run `python3 scripts/backup.py notification`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `NOTIFICATION_DB_RUNTIME_PASSWORD`, `NOTIFICATION_DB_RELAY_PASSWORD`, `NOTIFICATION_KAFKA_PASSWORD`, `NOTIFICATION_CLIENT_SECRET` | Delete the Keychain item and deliver again |
| `NOTIFICATION_DB_PASSWORD` | Set a new password on the role (`alter role notification password ...`), store the same value in the Keychain item and deliver |
| Certificates | Issued again by every delivery from the local authority |
