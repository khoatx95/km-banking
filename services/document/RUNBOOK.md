# document runbook

## Overview

`document` keeps the files of each application and the signed terms
([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)), with its own PostgreSQL database and
object store. It serves applicants, `ekyc`, `integration` and `review` on `https://document:8080`, inside the network only.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-document-1`, `kbi-local-document-db-1`, `kbi-local-document-objects-1` (SeaweedFS); `application`, `integration`, `identity`, and the shared Kafka, Kafka Connect, Keycloak and OpenBao ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_document-db-data`, `kbi-local_document-db-backups`, `kbi-local_document-objects-data`, `kbi-local_document-objects-backups`, and the certificate volumes |
| Outbox relay | Connector `document` in Kafka Connect, publishing `document.*` |
| Callers | Step tokens of `identity` (upload and terms text) and recovery tokens (captures of a recovery); the clients `ekyc`, `integration` and `review`; staff with the role `operator` (dead letters) |

| Job | When (UTC) |
| --- | --- |
| Finish confirmed signings | every 30 s |
| Delete objects of erased applications | every minute |
| Audit checkpoint | every minute |
| Erasure of ended applications and recoveries | 02:30 |
| Count of overdue recovery erasures | every minute |
| Clean-up of processed messages | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit, after `identity`, `application` and `integration`:

```sh
python3 scripts/deliver-local.py document
```

Delivery provisions the certificates, the Kafka identity and its access rules, the Keycloak client and
its audiences, the database roles, the wrapping key and AppRole in OpenBao and the object store with
its one credential, then starts the service and registers the connector. Stop with
`docker stop kbi-local-document-1`; the service finishes the request and event in hand within 20
seconds, and unread events stay in Kafka for 7 days.

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py document /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-document-1`, one ECS JSON object per line. No line holds a name, a
  file, a grant or a key.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/document`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- Document metrics: `kbi.document.files` by kind, `.reads` by reader, `.signings` by state,
  `.signings.postponed`, `.terms.refused`, `.erasures`, `.dead.letters`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| Uploads and reads answer 503 with `Retry-After` | The object store, the key service or `application` did not answer, a circuit breaker is open, or ten reads already hold a file | Check `kbi-local-document-objects-1`, OpenBao (unsealed?) and `application` |
| A capture of a recovery answers 503 | `identity` did not answer, or the object store or key service did not | Check them; the app repeats the upload with the same file ID |
| Alert `RecoveryErasureOverdue` | The captures of an expired or cancelled recovery are more than a day past their 30 days | Read the log of the 02:30 job; check that the database accepts `erase_recovery` and that the job ran |
| `signings.postponed` rises | `application`, `integration`, the provider or the token endpoint did not answer | Check those services; `onboarding` sends the command again and the job retries confirmed signings |
| `terms.refused` rises | A command named a version or digest that the service does not hold | Compare `ONBOARDING_TERMS_VERSION` and `ONBOARDING_TERMS_DIGEST` with [terms.yaml](src/main/resources/terms/terms.yaml) |
| The start fails with `are known with other words` | A text of the terms changed under a version that was already used | Give the changed text a new version and its approval |
| A read answers 500 | The stored object is not what was uploaded | Keep the object, restore it from the backup, and report it as a security incident |
| Events on a dead-letter topic `document.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py document /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | No result and no audit event is published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database and the objects are copied before each delivery and every day: delivery schedules
  `python3 scripts/backup.py document` as a LaunchAgent (log `~/Library/Logs/kbi-backup-document.log`).
  A backup is deleted after 35 days. The restore drill is `python3 scripts/restore-drill.py document`.
  Restoring is described in [local delivery](../../deploy/local/README.md#data).
- The objects and the data keys in the database are both encrypted. Neither can be read without the
  wrapping key in OpenBao: keep OpenBao's own backup as long as any backup of this service.
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py document` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker, `kbi-local-document-db-1` and `kbi-local-document-objects-1` run, then run
  `python3 scripts/backup.py document`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `DOCUMENT_DB_RUNTIME_PASSWORD`, `DOCUMENT_DB_RELAY_PASSWORD`, `DOCUMENT_KAFKA_PASSWORD`, `DOCUMENT_CLIENT_SECRET`, `DOCUMENT_KEY_SERVICE_SECRET_ID`, `DOCUMENT_STORE_ACCESS_KEY`, `DOCUMENT_STORE_SECRET_KEY` | Delete the Keychain item and deliver again |
| `DOCUMENT_DB_PASSWORD` | Set a new password on the role (`alter role document password ...`), store the same value in the Keychain item and deliver |
| Wrapping key `document-data` | Rotate it in OpenBao (`bao write -f transit/keys/document-data/rotate`); new data keys use the new version and old ones stay readable. Never delete the key: every file would be lost |
| Certificates | Issued again by every delivery from the local authority |
