# risk runbook

## Overview

`risk` decides about each application from the results of the other checks
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)), with its own PostgreSQL database.
It serves `review` on `https://risk:8080`, inside the network only.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-risk-1`, `kbi-local-risk-db-1`; `ekyc`, `screening`, `identity`, and the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_risk-db-data`, `kbi-local_risk-db-backups`, `kbi-local_risk-certs`, `kbi-local_risk-db-certs` |
| Outbox relay | Connector `risk` in Kafka Connect, publishing `risk.*` |
| Callers | The client `review`; staff with the role `operator` (dead letters) |

| Job | When (UTC) |
| --- | --- |
| Audit checkpoint | every minute |
| Erasure of ended applications | 02:30 |
| Clean-up of processed messages | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit, after `ekyc`, `screening` and `identity`:

```sh
python3 scripts/deliver-local.py risk
```

Delivery provisions the certificates, the Kafka identity and its access rules, the Keycloak client and
its audiences and the database roles, then starts the service and registers the connector. Stop with
`docker stop kbi-local-risk-1`; the service finishes the request and event in hand within 20
seconds, and unread events stay in Kafka for 7 days.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py risk /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-risk-1`, one ECS JSON object per line. No line holds a name, an
  identity number or other customer data.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/risk`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- risk metrics: `kbi.risk.decisions` by outcome, `.decisions.postponed`, `.dead.letters`,
  `.erasures`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| `decisions.postponed` rises, applications wait in `RISK_PENDING` | `ekyc`, `screening`, `identity` or the token endpoint did not answer, or a circuit breaker is open | Check those services; `onboarding` sends the command again |
| Many decisions `REVIEW` with `input-ekyc-missing` or `input-screening-missing` | The command named no check, or the check belongs to another application | Compare the check IDs of the decision (`KBI_TOKEN=<token> python3 scripts/service-request.py risk /v1/decisions/<decisionId>`) with `ekyc` and `screening` |
| The start fails with `is known with other content` | The rule file changed under a version that was already used | Give the changed file a new version and its approval |
| Requests answer 503 without a reason | The database is unavailable, locked or out of connections | Check `kbi-local-risk-db-1` |
| Events on a dead-letter topic `risk.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py risk /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | No decision and no audit event is published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py risk` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-risk.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py risk`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py risk` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-risk-db-1` run, then run `python3 scripts/backup.py risk`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `RISK_DB_RUNTIME_PASSWORD`, `RISK_DB_RELAY_PASSWORD`, `RISK_KAFKA_PASSWORD`, `RISK_CLIENT_SECRET` | Delete the Keychain item and deliver again |
| `RISK_DB_PASSWORD` | Set a new password on the role (`alter role risk password ...`), store the same value in the Keychain item and deliver |
| Certificates | Issued again by every delivery from the local authority |
