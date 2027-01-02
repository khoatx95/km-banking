# console runbook

## Overview

`console` serves the pages of staff
([SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md)), with its own PostgreSQL database
for their sessions. It publishes no port: staff open `https://127.0.0.1:18300/console`, which
`gateway` passes on.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-console-1`, `kbi-local-console-db-1`; `gateway`, `review`, `onboarding`, `audit`, `screening`, `identity` and Keycloak |
| Volumes | `kbi-local_console-db-data`, `kbi-local_console-db-backups`, `kbi-local_console-certs`, `kbi-local_console-db-certs` |
| Callers | Staff with a browser |

| Job | When |
| --- | --- |
| Removal of ended sessions and unfinished sign-ins | every minute |

## Start and stop

Deliver, or deliver again, from a clean commit, after `review`, `onboarding`, `audit` and
`screening`, then `gateway`:

```sh
python3 scripts/deliver-local.py console
```

Delivery provisions the certificates, the database role and the Keycloak sign-in flow and client,
then starts the service. Stop with `docker stop kbi-local-console-1`; the service finishes the
requests in hand within 30 seconds. Signed-in staff stay signed in, because sessions are in the
database.

## Staff accounts

Accounts are made in the Keycloak administration console
([platform](../../deploy/local/README.md#platform)): a user of the realm `kbi` with a temporary
password and one of the roles `reviewer`, `operator`, `auditor`, `compliance` or `support`. At the first sign-in
the person sets the password and a time-based second factor. Removing a role or disabling the user
takes effect at the next renewal of the session, at most 5 minutes later.

## Support and recovery cases

Support works by phone number and learns only `DONE` or `NO_ACCOUNT`. `identity` audits every request
with the person, and a suspension with its reason; many `NO_ACCOUNT` from one person are a search for
customers by trying numbers. Give the role `support` to nobody who reviews cases: the same person
could record an objection and then decide it.

A reviewer of a recovery case with an objection does not clear it by calling the registered number:
whoever asks for the recovery may hold the SIM card.

## Health and diagnostics

- Readiness (includes the database), inside the network:
  `docker exec kbi-local-console-1 /opt/java/bin/java -cp /probe HealthProbe https://127.0.0.1:8080/actuator/health/readiness /certs/ca.pem`.
- Logs: `docker logs kbi-local-console-1`, one ECS JSON object per line. A request line holds the
  method, the route template, the status and the duration; no cookie, token, query or value of a
  path.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/console`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`.
- console metrics: `console.sign_ins` by `result`, `console.sessions.ended` by `cause`.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| `sign-in refused: NOT_STAFF` | No second factor, or no role of the console | Check the user's roles and second factor in Keycloak |
| `sign-in refused: SIGN_IN` | The answer of Keycloak did not belong to a sign-in of this browser, or Keycloak refused the code | Sign in again; if every sign-in fails, check the client `console` and its secret by delivering again |
| Sign-in or a page answers 503 | Keycloak or `console-db` did not answer, or their breaker is open | Check them, then retry |
| "This area is unavailable" on one area | `review`, `onboarding`, `audit`, `screening` or `identity` did not answer in time | Check that service; the other pages work |
| "This area is unavailable" on the audit search only | The search of `audit` is switched off (`audit.features.search-enabled`) | Deliver `audit` with the search on |
| "Nothing was changed: someone else acted" | Two people acted on the same case, application or hold | Reload and continue from what is shown |
| "A second person has to do this" | The person who asked or proposed tried to confirm or approve | Another compliance person does the second step |
| "Nothing was changed: the copy differs" | The approver's blocklist file does not hold the numbers of the proposal, or the proposal no longer waits | Compare the two files outside the console; the list in force is unchanged |
| "Line N of the file is not an identity number" | The file is not one number of 12 digits a line | Correct the file and send it again; nothing was sent |
| `access denied` | A person asked for a page of another role | Nothing, unless it repeats for one person |

## Backup and restore

- The database is dumped before each delivery and every day: delivery schedules
  `python3 scripts/backup.py console` as a LaunchAgent (log
  `~/Library/Logs/kbi-backup-console.log`). A backup is deleted after 35 days. The restore drill is
  `python3 scripts/restore-drill.py console`. Restoring is described in
  [local delivery](../../deploy/local/README.md#data).
- The database holds only sessions. After a loss, staff sign in again; restore it only to read what
  it held. After a restore, remove the old sessions: `delete from staff_session;`.
- Alert `RestoreDrillOverdue` (Prometheus): no passed restore drill for 40 days. Run
  `python3 scripts/restore-drill.py console` and repair what it reports before 90 days pass
  (PRD-003 NFR-008).
- Alert `BackupMissing` (Prometheus): no successful backup for 26 hours. Read the log, check that
  Docker and `kbi-local-console-db-1` run, then run `python3 scripts/backup.py console`.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it. Migrations only add, so a rollback keeps the data.

## Secrets and keys

All secrets are Keychain items `kbi-local/<NAME>` ([secrets](../../deploy/local/README.md#secrets)).

| Secret | Rotation |
| --- | --- |
| `CONSOLE_DB_RUNTIME_PASSWORD`, `CONSOLE_CLIENT_SECRET` | Delete the Keychain item and deliver again |
| `CONSOLE_DB_PASSWORD` | Set a new password on the role (`alter role console password ...`), store the same value in the Keychain item and deliver |
| `CONSOLE_SESSION_KEY` | Delete the Keychain item, deliver again and run `delete from staff_session; delete from sign_in_attempt;` in `console-db`: rows of the old key cannot be read. Everyone signs in again |
| Certificates | Issued again by every delivery from the local authority |
