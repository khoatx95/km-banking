# integration runbook

## Overview

`integration` calls every outside system for the onboarding services
([SAD-002](../../docs/architecture/SAD-002-integration-adapters.md)). It serves them on
`https://integration:8080`, inside the network only, keeps a record of each operation (no data of it) in its PostgreSQL
database and publishes audit events and signing results. In the local stack its providers are the
simulator.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-integration-1`, `kbi-local-integration-db-1`, `kbi-local-simulator-1`; the shared Kafka, Kafka Connect and Keycloak ([platform](../../deploy/local/README.md#platform)) |
| Volumes | `kbi-local_integration-db-data`, `kbi-local_integration-db-backups`, `kbi-local_integration-certs`, `kbi-local_integration-db-certs`, `kbi-local_simulator-certs` |
| Outbox relay | Connector `integration` in Kafka Connect, publishing `integration.audit-recorded.v1`, `integration.audit-checkpointed.v1`, `integration.e-signature-completed.v1` and `integration.heartbeat.integration` |
| Callers | The onboarding services, each with its own token of Keycloak realm `kbi`; the signature provider on the callback; staff with the role `operator` for the replay |

| Job | When (UTC) |
| --- | --- |
| Operations without an outcome become unknown | every 30 seconds |
| Audit checkpoint | every minute |
| Erasure of ended applications | 02:30 |
| Clean-up of processed messages | 03:00 |

## Start and stop

Deliver, or deliver again, from a clean commit:

```sh
python3 scripts/deliver-local.py integration
```

Delivery provisions the certificates, the Kafka identity and its access rules and the database roles,
then starts the service and registers the connector. Stop with `docker stop kbi-local-integration-1`;
calls in hand have 20 seconds to finish. An operation that a killed process left running becomes
`OUTCOME_UNKNOWN` within 90 seconds of the next start.

## Health and diagnostics

- Readiness (includes the database, not the providers):
  `python3 scripts/service-request.py integration /actuator/health/readiness`. No port is published
  (PRD-004 AC-003); the script asks from a container of the network `services` and checks the
  certificate.
- Logs: `docker logs kbi-local-integration-1`, one ECS JSON object per line. No line holds a request
  or response of a provider; one line per provider answer names the operation and status.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/integration`
  ([slo.yaml](slo.yaml)): `kbi_integration_calls_total` and `_duration_seconds` by adapter,
  operation and outcome, `kbi_integration_breaker_state` (0 closed, 1 open, 2 half open),
  `kbi_integration_permits_used`, `kbi_integration_outcomes_unknown_total`,
  `kbi_integration_callbacks_rejected_total`, `kbi_integration_credentials_next_total`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| `503` with reason `feature-off` | The adapter's flag is off | Set `integration.features.<adapter>-enabled` and deliver again |
| `503` with `breaker-open` | The provider failed too often; it is tried again after 30 s | Check the provider; nothing to do once it recovers |
| `503` with `lane-full` or `rate-limited` | More calls at once, or per second, than the limit | Check the provider's latency before raising a limit |
| `503` with `provider-not-connected` | No connection to the provider | Check the address, network and certificate |
| `503` with `provider-refused-credential`; `kbi_integration_credentials_next_total` rises | The current credential is refused | Put the new credential in the current slot and deliver |
| `504` `OUTCOME_UNKNOWN` | The provider may have acted | The calling service looks the result up (core banking: find by reference) before anything else; never repeat under a new reference |
| Callbacks rejected, reason `signature` | Wrong key or clock difference over 5 minutes | Compare the callback keys and the clocks |
| Events on a dead-letter topic `integration.*.dlt` | An event was invalid or could not be processed | Fix the cause, then replay them as an operator: `KBI_TOKEN=<token> python3 scripts/service-request.py integration /v1/dead-letter-replays --method POST`. Dead letters stay 7 days |
| The connector is stopped | Audit and result events are not published | `docker logs kbi-local-connect-1`; deliver again to register the connector |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py integration` as a LaunchAgent. A backup is deleted after 35 days. The
  restore drill is `python3 scripts/restore-drill.py integration`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- After a restore, operations between the backup and the failure are unknown to the service; repeat
  an operation that cannot be repeated only after looking it up at the provider.
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py integration` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Run
  `python3 scripts/backup.py integration`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy. To go back from a
healthy release, revert the change in a commit and deliver it. Migrations only add, so a rollback
keeps the data. To stop using one provider without a rollback, switch its adapter's flag off.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `INTEGRATION_DB_RUNTIME_PASSWORD`, `INTEGRATION_DB_RELAY_PASSWORD`, `INTEGRATION_KAFKA_PASSWORD` | Delete the Keychain item and deliver again |
| `INTEGRATION_DB_PASSWORD` | Set a new password on the role, store the same value in the Keychain item and deliver |
| Provider credential | Configure the new one as the next credential, change it at the provider, then make it the current one |
| `INTEGRATION_CALLBACK_KEY` | Configure the new one as the next key, change it at the provider, then make it the current one |
| `INTEGRATION_CLIENT_SECRET` | Change it in Keycloak and the Keychain item, then deliver |
| Certificates | Issued again by every delivery from the local authority |
