# onboarding runbook

## Overview

`onboarding` keeps the workflow of each account-opening application
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)): its status, timers and commands, in
its own PostgreSQL database. It serves the BFF, the customer and operators on
`https://onboarding:8080`, inside the network only, sends commands to the services that carry each step and reads their results.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-onboarding-1`, `kbi-local-onboarding-db-1`; `identity`, and the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_onboarding-db-data`, `kbi-local_onboarding-db-backups`, `kbi-local_onboarding-certs`, `kbi-local_onboarding-db-certs` |
| Outbox relay | Connector `onboarding` in Kafka Connect, publishing `onboarding.*` |
| Callers | The BFF (client `bff`), customers with a step token of one application, staff with the role `operator` |

| Job | When (UTC) |
| --- | --- |
| Due timers and resends of commands | every 10 seconds |
| Audit checkpoint | every minute |
| Erasure of ended applications | 02:30 |
| Clean-up of processed messages | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit, after `application` and `identity`:

```sh
python3 scripts/deliver-local.py onboarding
```

Delivery provisions the certificates, the Kafka identity and its access rules, the Keycloak client and
its audiences and the database roles, then starts the service and registers the connector. Stop with
`docker stop kbi-local-onboarding-1`; the service finishes the request and event in hand within 20
seconds, and unread events stay in Kafka for 7 days. Timers that fell due while it was stopped fire
after the start.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py onboarding /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-onboarding-1`, one ECS JSON object per line. No line holds a phone
  number or customer data.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/onboarding`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- Workflow metrics: `kbi.onboarding.applications.started` and `.finished`, `.steps.duration`,
  `.steps.timeouts`, `.recovery.waiting`, `.compensation.stuck`, `.dead.letters`, `.erasures`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| Requests answer 503 with reason `NEW_APPLICATIONS_OFF` | New applications are switched off | Set `ONBOARDING_NEW_APPLICATIONS=true` when the services of the steps exist |
| Requests answer 503 with reason `UNAVAILABLE` | `identity`, `application` or the token endpoint did not answer, or its circuit breaker is open | Check that service; the breaker tries again after 10 seconds. The caller repeats with the same `Idempotency-Key` |
| Requests answer 503 without a reason | The database is unavailable, locked or out of connections | Check `kbi-local-onboarding-db-1` |
| Applications stay in a `_PENDING` status | No result arrives | Check the service of the step. The command is sent again up to hourly; after 24 hours the application returns to `DRAFT` |
| `recovery.waiting` above zero | Account creation failed 5 times or timed out | An operator retries or abandons it on the Applications page of the [console](../console/README.md) |
| `compensation.stuck` above zero | A compensation command got no answer for an hour | Check `identity`, `provisioning` or `document`; the command is sent again by itself |
| Events on a dead-letter topic `onboarding.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py onboarding /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | No command and no audit event is published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py onboarding` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-onboarding.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py onboarding`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- A restored database is behind the other services: results that arrived after the backup are read
  again from Kafka only within its retention of 7 days.
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py onboarding` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-onboarding-db-1` run, then run `python3 scripts/backup.py onboarding`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data. An
application keeps the workflow version it started with.

Turn `ONBOARDING_TERMS_ACCEPTANCE` on only after the delivery of this release has succeeded. To go
back, turn it off. An image from before workflow version 2 cannot continue an application of that
version, so do not deploy one while such an application is open.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `ONBOARDING_DB_RUNTIME_PASSWORD`, `ONBOARDING_DB_RELAY_PASSWORD`, `ONBOARDING_KAFKA_PASSWORD`, `ONBOARDING_CLIENT_SECRET` | Delete the Keychain item and deliver again |
| `ONBOARDING_DB_PASSWORD` | Set a new password on the role (`alter role onboarding password ...`), store the same value in the Keychain item and deliver |
| Certificates | Issued again by every delivery from the local authority |
