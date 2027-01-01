# DEC-036: Restore drills without a delivery

## What

When the restore of a database is tested if the service is not delivered, which
[PRD-003](../../docs/prd/PRD-003-data-platform.md) NFR-008 requires at least every 90 days.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2026-12-30
- Decided: 2026-12-30
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

The restore drill ran only as a step of a delivery. A service that was not delivered for 90 days had
no drill in that time, and nothing said so.

## Where

`scripts/backup.py`, the backup rules of `scripts/deliver-local.py` and
[deploy/local/README.md](../../deploy/local/README.md).

## When

The scheduled backup of a service (`scripts/backup.py <name> --schedule`). Revisit before a hosted
environment, where the drill of AC-019 runs on other infrastructure.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its
suggestion and to record the decisions. The table holds what Claude chose.

| Topic | Choice | Reason |
|---|---|---|
| Who runs it | The scheduled backup job, after its backup | It already runs hourly with the keys and Docker; no second schedule |
| How often | When no drill passed for 30 days | Two runs may be missed and the 90 days still hold |
| Evidence | The report `build/reports/restore-drill/<name>.json`; without it the drill runs again | The drill already writes it; a lost report costs one extra drill |
| Failure | The job fails and tries again at its next run; the alert `RestoreDrillOverdue` fires after 40 days without a passed drill | 50 days remain to repair before NFR-008 is missed |

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| Machine off | Neither backups nor drills run; the alert also needs the machine |
| Evidence kept | Only the last report of each service is kept, in a directory that the repository ignores |
| Hosted environment | NFR-003 and AC-019 (5 minutes of data lost, 60 minutes to restore) are not met by daily dumps |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the table.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| In the backup job, every 30 days | No new schedule or secret | The job takes longer once a month | NFR-008 |
| A schedule of its own | Independent of backups | A second LaunchAgent for each service | NFR-008 |
| Only at delivery | Nothing to build | No drill for a service that is not delivered | NFR-008 unmet |

## Anti-patterns

- Counting a failed drill as a test of the restore.
- Alerting only when the 90 days are already over.

## Verification

- `python3 scripts/test-backup.py` checks that a drill runs after 30 days, after a failure and without
  a report, that the time of the last passed drill is sent and, with promtool, that the alert fires
  after 40 days and not after 39.
