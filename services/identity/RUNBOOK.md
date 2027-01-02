# identity runbook

## Overview

`identity` verifies phone numbers, binds a device and a passkey to each application and issues step
tokens ([SAD-001](../../docs/architecture/SAD-001-onboarding-core.md)), suspends credentials and
checks authentications ([SAD-005](../../docs/architecture/SAD-005-credential-recovery.md)), with its
own PostgreSQL database. It serves `onboarding`, the BFF, `risk` and `notification` on
`https://identity:8080`, inside the network only.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-identity-1`, `kbi-local-identity-db-1`; `application`, `integration`, and the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_identity-db-data`, `kbi-local_identity-db-backups`, `kbi-local_identity-certs`, `kbi-local_identity-db-certs` |
| Outbox relay | Connector `identity` in Kafka Connect, publishing `identity.*` |
| Callers | The clients `onboarding`, `bff`, `risk` and `notification`; staff with the role `operator` or `support`; anyone for the public keys `GET /v1/keys` |

| Job | When (UTC) |
| --- | --- |
| Codes waiting to be sent | every 500 ms |
| Audit checkpoint | every minute |
| Erasure of ended applications | 02:30 |
| Clean-up of processed messages and codes older than one day | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit, after `application` and `integration`:

```sh
python3 scripts/deliver-local.py identity
```

Delivery provisions the certificates, the Kafka identity and its access rules, the Keycloak client and
its audiences and the database roles, then starts the service and registers the connector. Stop with
`docker stop kbi-local-identity-1`; the service finishes the request and event in hand within 20
seconds, and unread events stay in Kafka for 7 days. A code that was not sent is sent after the start
while it is still valid (3 minutes).

## Health and diagnostics

- Readiness (includes the database):
  `python3 scripts/service-request.py identity /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-identity-1`, one ECS JSON object per line. No line holds a phone
  number, a code or customer data.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/identity`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- Identity metrics: `kbi.identity.codes.requested`, `.codes.limited`, `.step.tokens`,
  `.proofs.refused`, `.erasures`, `.suspensions` (label `cause`: `CUSTOMER`, `SUPPORT`),
  `.authentications` (label `outcome`: `ACCEPTED`, `REFUSED`).
- Recovery metrics: `kbi.identity.recoveries.started`, `.finished` (label `status`), `.objections` (label `source`),
  `.duration` (label `step`: the status that ended), `.two.accounts`, `.overdue`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| A customer gets no code | The message could not be sent, or the number had 5 codes within 60 minutes | Check `integration`; a waiting code is sent again every 15 seconds while it is valid |
| `codes.limited` rises | Someone asks for codes faster than the limit | Check the calls of the BFF; the limit of a number ends by itself |
| A customer gets no challenge or step token (404) | Their credentials are suspended, or their application has no binding | Check the audit trail of the application for `credentials-suspended` and `credentials-suspension-requested`. No operation ends a suspension (PRD-005 FR-004); only a completed recovery does |
| Alert `RecoveryObjection` | A customer or support objected to a recovery | It is in review, or goes there when its checks end. Look at the audit trail of the application and at the case in `console`; a wave can mean that SIM cards were taken over |
| Alert `IdentityRecoveryHighErrorRate` | More than 0.5% of the requests of recovery and suspension fail with a server error (PRD-005 NFR-008) | Check the database and the token endpoint. If it stays over 0.5% for 5 minutes, turn the recovery flag off (PRD-005 Rollout); suspensions stay |
| Alert `IdentityRecoveryErasureOverdue` | Expired or cancelled recoveries are older than 31 days | Check that the erasure job runs and that no statement of `erase_recovery` fails |
| A recovery stays in `WAITING` | The wait starts with the first accepted message about it (PRD-005 FR-025) | Until DEC-048 is decided nothing reports the message, so the wait does not start by itself |
| A recovery stays in `CHECKING` or `IN_REVIEW` | A command is not answered | It is sent again after 1, 2, 4 ... minutes and then hourly; check `ekyc`, `review` and the connector. After 24 hours without an answer of the checks it goes back to `STARTED` |
| A start answers 503 with no fault elsewhere | The feature flag is off | Expected outside the local stack (PRD-005 Rollout) |
| `recoveries.two.accounts` rises | A customer has two open accounts | It must not happen; check the subject's applications |
| `suspensions` rises | Many customers or support suspend credentials | Check the audit trail for who asked; a wave can mean fraud, or a support account that is misused |
| `proofs.refused` rises | Signatures or passkey responses do not verify | Check the app version; repeated refusals for one application need a look at its audit trail |
| `a phone owner check waits for another service` | `application` or the token endpoint did not answer, or its circuit breaker is open | Check that service; `onboarding` sends the command again |
| Requests answer 503 without a reason | The database is unavailable, locked or out of connections | Check `kbi-local-identity-db-1` |
| Events on a dead-letter topic `identity.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py identity /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | No result and no audit event is published | `docker logs kbi-local-connect-1`; deliver again to register the connector. PostgreSQL keeps at most 2 GB of change log for it |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py identity` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-identity.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py identity`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- A restored database cannot read its numbers without the same `IDENTITY_COLUMN_KEY`, and finds no
  customer by number without the same `IDENTITY_HASH_KEY`: keep both as long as any backup.
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py identity` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-identity-db-1` run, then run `python3 scripts/backup.py identity`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

Recovery has a flag, `identity.features.recovery-enabled` (`IDENTITY_RECOVERY_ENABLED`). Turn it off when a
credential was replaced for the wrong person, when a customer has two active credentials, or when the server error
rate exceeds 0.5% for 5 minutes (PRD-005 Rollout). No recovery starts then, open ones stop before the replacement
and go on when the flag is on again, and suspensions stay. `IDENTITY_RECOVERY_REVIEW_EVERY_CASE=true` sends every
recovery to review, as for the first 4 weeks after a launch.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `IDENTITY_DB_RUNTIME_PASSWORD`, `IDENTITY_DB_RELAY_PASSWORD`, `IDENTITY_KAFKA_PASSWORD`, `IDENTITY_CLIENT_SECRET` | Delete the Keychain item and deliver again |
| `IDENTITY_DB_PASSWORD` | Set a new password on the role (`alter role identity password ...`), store the same value in the Keychain item and deliver |
| `IDENTITY_STEP_PRIVATE_KEY` | Delete the item and deliver again. Step tokens signed before are refused; they live 5 minutes |
| `IDENTITY_COLUMN_KEY` | Add a key as `identity.keys.column.[2]` and set `IDENTITY_COLUMN_KEY_VERSION=2`; keep key 1 while any value or backup was written with it. Delivery passes only version 1: add the new secret to `SERVICES` and compose.yaml first |
| `IDENTITY_HASH_KEY` | Not rotatable: a number is found by its hash |
| Certificates | Issued again by every delivery from the local authority |
