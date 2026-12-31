# provisioning runbook

## Overview

`provisioning` opens and closes the customer records and accounts in the core banking system
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)), with its own PostgreSQL database.
It serves `provisioning` on `https://provisioning:8080`, inside the network only.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-provisioning-1`, `kbi-local-provisioning-db-1`; `application`, `integration`, and the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_provisioning-db-data`, `kbi-local_provisioning-db-backups`, `kbi-local_provisioning-certs`, `kbi-local_provisioning-db-certs` |
| Outbox relay | Connector `provisioning` in Kafka Connect, publishing `provisioning.*` |
| Callers | Staff with the role `operator` (state of an account opening, dead letters); the work arrives as events |

| Job | When (UTC) |
| --- | --- |
| Audit checkpoint | every minute |
| Erasure of ended applications | 02:30 |
| Clean-up of processed messages | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit, after `application` and `integration`:

```sh
python3 scripts/deliver-local.py provisioning
```

Delivery provisions the certificates, the Kafka identity and its access rules, the Keycloak client and
its audiences and the database roles, then starts the service and registers the connector. Stop with
`docker stop kbi-local-provisioning-1`; the service finishes the request and event in hand within 20
seconds, and unread events stay in Kafka for 7 days.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py provisioning /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-provisioning-1`, one ECS JSON object per line. No line holds a name, an
  identity number or other customer data.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/provisioning`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- provisioning metrics: `kbi.provisioning.tries` by `outcome`, `.requests.exhausted`,
  `.accounts.closed`, `.dead.letters`, `.erasures`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| `tries` with `outcome="unavailable"` rises | `application`, `integration` or the core banking system did not answer, or a circuit breaker is open | Check them; `onboarding` sends the command again |
| `requests.exhausted` rises, applications wait in `MANUAL_RECOVERY` | 5 tries failed | Read the last outcome: `KBI_TOKEN=<token> python3 scripts/service-request.py provisioning /v1/applications/<applicationId>/account-opening`, fix the cause, then retry or abandon the application in `onboarding` |
| Outcome `not-approved` or `terms-not-signed` | The event of `risk`, `review` or `document` has not arrived, or the command is wrong | Check consumer lag and the dead-letter topics |
| Outcome `unreadable` or `declined` | The customer data is incomplete, or the core banking system refused | Check the data in `application` and the reason in the core banking system |
| Events on a dead-letter topic `provisioning.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py provisioning /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | No result and no audit event is published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py provisioning` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-provisioning.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py provisioning`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py provisioning` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-provisioning-db-1` run, then run `python3 scripts/backup.py provisioning`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `PROVISIONING_DB_RUNTIME_PASSWORD`, `PROVISIONING_DB_RELAY_PASSWORD`, `PROVISIONING_KAFKA_PASSWORD`, `PROVISIONING_CLIENT_SECRET` | Delete the Keychain item and deliver again |
| `PROVISIONING_DB_PASSWORD` | Set a new password on the role (`alter role provisioning password ...`), store the same value in the Keychain item and deliver |
| Certificates | Issued again by every delivery from the local authority |
