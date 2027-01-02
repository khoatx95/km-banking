# ekyc runbook

## Overview

`ekyc` checks the captured identity card and face of each applicant
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)), with its own PostgreSQL database.
It serves `risk` and `review` on `https://ekyc:8080`, inside the network only.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-ekyc-1`, `kbi-local-ekyc-db-1`; `application`, `document`, `integration`, and the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_ekyc-db-data`, `kbi-local_ekyc-db-backups`, `kbi-local_ekyc-certs`, `kbi-local_ekyc-db-certs` |
| Outbox relay | Connector `ekyc` in Kafka Connect, publishing `ekyc.*` |
| Callers | The clients `risk` and `review`; staff with the role `operator` (dead letters) |
| Commands | `onboarding.ekyc-requested.v1`; `identity.recovery-check-requested.v1` |

| Job | When (UTC) |
| --- | --- |
| Audit checkpoint | every minute |
| Erasure of ended applications and recoveries | 02:30 |
| Count of overdue recovery erasures | every minute |
| Clean-up of processed messages | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit, after `application`, `document` and `integration`:

```sh
python3 scripts/deliver-local.py ekyc
```

Delivery provisions the certificates, the Kafka identity and its access rules, the Keycloak client and
its audiences and the database roles, then starts the service and registers the connector. Stop with
`docker stop kbi-local-ekyc-1`; the service finishes the request and event in hand within 20
seconds, and unread events stay in Kafka for 7 days.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py ekyc /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-ekyc-1`, one ECS JSON object per line. No line holds a name, an
  identity number or other customer data.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/ekyc`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- eKYC metrics: `kbi.ekyc.checks` by outcome, `.checks.postponed`, `.dead.letters`,
  `.erasures`, `.recovery.checks` by outcome, `.recovery.erasures`, `.recoveries.overdue`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| `checks.postponed` rises, applications wait in `EKYC_PENDING` | `document`, `application`, `integration`, a provider or the token endpoint did not answer, or a circuit breaker is open | Check those services; `onboarding` sends the command again |
| Results `RECAPTURE` with `capture-missing` | The newest files of the application are not all there, or the `CHIP` file has no data groups | The applicant captures again with a current app; it counts against no limit |
| Results with `chip-data-changed`, `chip-not-authentic` or `portrait-not-from-chip` | A data group differs from its signed hash, the security object is not genuine, or the portrait file is not the one of the chip | A few can be a bad read. Many from one version of the app point to a defect in it; many otherwise to an attack |
| Results `RECAPTURE` with `capture-unreadable` | The `CHIP` file breaks its form, or a provider could not use an image | Check the app version that captured; this counts against the limit of three |
| `checks.postponed` rises, recoveries wait in `CHECKING` | The same causes; also `application` did not give the identity number of the account | Check those services; `identity` sends the command again |
| Alert `RecoveryErasureOverdue` | The checks of an expired or cancelled recovery are more than a day past their 30 days | Read the log of the 02:30 job; check that the database accepts `erase_recovery` and that the job ran |
| The start fails with `is known with other content` | The policy file changed under a version that was already used | Give the changed file a new version and its approval |
| Requests answer 503 without a reason | The database is unavailable, locked or out of connections | Check `kbi-local-ekyc-db-1` |
| Events on a dead-letter topic `ekyc.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py ekyc /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | No result and no audit event is published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py ekyc` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-ekyc.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py ekyc`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py ekyc` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-ekyc-db-1` run, then run `python3 scripts/backup.py ekyc`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `EKYC_DB_RUNTIME_PASSWORD`, `EKYC_DB_RELAY_PASSWORD`, `EKYC_KAFKA_PASSWORD`, `EKYC_CLIENT_SECRET` | Delete the Keychain item and deliver again |
| `EKYC_DB_PASSWORD` | Set a new password on the role (`alter role ekyc password ...`), store the same value in the Keychain item and deliver |
| Certificates | Issued again by every delivery from the local authority |
