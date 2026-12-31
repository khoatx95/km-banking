# screening runbook

## Overview

`screening` checks each applicant against the watchlists, the blocklist, the existing customers and the
open applications ([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)), with its own
PostgreSQL database. It serves `risk`, `review` and compliance staff on `https://screening:8080`, inside the network only.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-screening-1`, `kbi-local-screening-db-1`; `application`, `integration`, and the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_screening-db-data`, `kbi-local_screening-db-backups`, `kbi-local_screening-certs`, `kbi-local_screening-db-certs` |
| Outbox relay | Connector `screening` in Kafka Connect, publishing `screening.*` |
| Callers | The clients `risk` and `review`; staff with the role `compliance` (blocklist) or `operator` (dead letters) |

| Job | When (UTC) |
| --- | --- |
| Audit checkpoint | every minute |
| Erasure of ended applications | 02:30 |
| Clean-up of processed messages | 03:00 |

## Blocklist

Compliance staff do this on the Blocklist page of the
[console](../console/README.md), with a file of one number a line. The page calls these operations:
a compliance person sends the whole list with `PUT /v1/blocklist-imports/{importId}` and an ID of
their own choice. Another compliance person finds it in `GET /v1/blocklist-imports?status=PENDING`, which
shows the numbers of entries, additions and removals against the list in force, and puts it in force with
`POST /v1/blocklist-imports/{importId}/approval`. Both bodies are
`{"identityNumbers": ["<12 digits>", ...]}`, at most 50,000 numbers. The approver sends their own copy,
taken from the original source and not from the proposer: `screening` approves only if it holds the same
numbers, in any order, and otherwise answers 409 `COPY_DIFFERS` and changes nothing. An approved list
replaces the one before it. To remove an entry, import the list without it. The service keeps only keyed hashes, so no
operation reads the list back: keep the source file under the bank's own rules.

## Start and stop

Deliver, or deliver again, from a clean commit, after `application` and `integration`:

```sh
python3 scripts/deliver-local.py screening
```

Delivery provisions the certificates, the Kafka identity and its access rules, the Keycloak client and
its audiences and the database roles, then starts the service and registers the connector. Stop with
`docker stop kbi-local-screening-1`; the service finishes the request and event in hand within 20
seconds, and unread events stay in Kafka for 7 days.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py screening /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-screening-1`, one ECS JSON object per line. No line holds a name, an
  identity number or other customer data.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/screening`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- Screening metrics: `kbi.screening.checks` by outcome, `.checks.postponed`, `.dead.letters`,
  `.erasures`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| `checks.postponed` rises, applications wait in `SCREENING_PENDING` | `application`, `integration`, a provider or the token endpoint did not answer, or a circuit breaker is open | Check those services; `onboarding` sends the command again |
| The start fails with `is known with other content` | The policy file changed under a version that was already used | Give the changed file a new version and its approval |
| Approval answers 409 | The import is approved already, or a newer list is in force | Import the list again |
| Requests answer 503 without a reason | The database is unavailable, locked or out of connections | Check `kbi-local-screening-db-1` |
| Events on a dead-letter topic `screening.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py screening /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | No result and no audit event is published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py screening` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-screening.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py screening`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- A restored database matches no listed or duplicate number without the same `SCREENING_HASH_KEY`:
  keep the key as long as any backup.
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py screening` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-screening-db-1` run, then run `python3 scripts/backup.py screening`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `SCREENING_DB_RUNTIME_PASSWORD`, `SCREENING_DB_RELAY_PASSWORD`, `SCREENING_KAFKA_PASSWORD`, `SCREENING_CLIENT_SECRET` | Delete the Keychain item and deliver again |
| `SCREENING_DB_PASSWORD` | Set a new password on the role (`alter role screening password ...`), store the same value in the Keychain item and deliver |
| `SCREENING_HASH_KEY` | Not rotatable in place: a number is found by its hash. A new key needs the blocklist imported again, and open applications screened before it are not seen as duplicates |
| Certificates | Issued again by every delivery from the local authority |
