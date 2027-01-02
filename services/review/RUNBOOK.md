# review runbook

## Overview

`review` queues the applications that the rules send to people, and reports what two of them decided
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)), with its own PostgreSQL database.
It serves `review` on `https://review:8080`, inside the network only.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-review-1`, `kbi-local-review-db-1`; `risk`, `ekyc`, `screening`, `document`, and the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_review-db-data`, `kbi-local_review-db-backups`, `kbi-local_review-certs`, `kbi-local_review-db-certs` |
| Outbox relay | Connector `review` in Kafka Connect, publishing `review.*` |
| Callers | Staff with the role `reviewer` (cases) and `operator` (dead letters) |

| Job | When (UTC) |
| --- | --- |
| Audit checkpoint and age of the cases | every minute |
| Erasure of ended applications and recoveries | 02:30 |
| Count of overdue recovery erasures | every minute |
| Clean-up of processed messages | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit, after `risk`, `ekyc`, `screening` and `document`:

```sh
python3 scripts/deliver-local.py review
```

Delivery provisions the certificates, the Kafka identity and its access rules, the Keycloak client and
its audiences and the database roles, then starts the service and registers the connector. Stop with
`docker stop kbi-local-review-1`; the service finishes the request and event in hand within 20
seconds, and unread events stay in Kafka for 7 days.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py review /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-review-1`, one ECS JSON object per line. No line holds a name, an
  identity number or other customer data.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/review`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- review metrics: `kbi.review.cases.opened`, `.cases.decided` by `outcome` and `in_time`,
  `.cases.late`, `.cases.postponed`, `.values.opened`, `.dead.letters`, `.erasures`,
  `.recovery.erasures`, `.recoveries.overdue`.
- NFR-009: the share of `.cases.decided` with `in_time="true"` should be at least 95%.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| Alert `ReviewCaseLate` | A case is older than 4 working hours | Ask reviewers to take the oldest cases; the Cases page of the [console](../console/README.md) shows the due time |
| A recovery case with an objection of `SUPPORT` | A caller said that somebody else recovers the account | Weigh it with the check. A call to the registered number proves nothing, because an attacker may hold the SIM card |
| Alert `RecoveryErasureOverdue` | The cases of an expired or cancelled recovery are more than a day past their 30 days | Read the log of the 02:30 job; check that the database accepts `erase_recovery` and that the job ran |
| `cases.postponed` rises, applications wait in `IN_REVIEW` | `risk` or the token endpoint did not answer, or the circuit breaker is open | Check them; `onboarding` sends the command again |
| A case or a value answers 503 | `risk`, `ekyc`, `screening` or `document` did not answer, or the database is unavailable | Check those services and `kbi-local-review-db-1`, then retry |
| Opening a value answers 422 | The chip file of the applicant cannot be read | Propose `MORE_INFORMATION` with `image-unreadable` |
| Events on a dead-letter topic `review.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py review /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | No result and no audit event is published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py review` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-review.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py review`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py review` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-review-db-1` run, then run `python3 scripts/backup.py review`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `REVIEW_DB_RUNTIME_PASSWORD`, `REVIEW_DB_RELAY_PASSWORD`, `REVIEW_KAFKA_PASSWORD`, `REVIEW_CLIENT_SECRET` | Delete the Keychain item and deliver again |
| `REVIEW_DB_PASSWORD` | Set a new password on the role (`alter role review password ...`), store the same value in the Keychain item and deliver |
| Certificates | Issued again by every delivery from the local authority |
