# DEC-035: Encryption of database backups

## What

How the database backups are encrypted, which
[PRD-003](../../docs/prd/PRD-003-data-platform.md) FR-025 and NFR-006 require and
[SAD-003](../../docs/architecture/SAD-003-data-platform.md) leaves open.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2026-12-30
- Decided: 2026-12-30
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: none

## Why

Until this decision `pg_dump` wrote plain dumps to the backup volumes. A copy of such a volume gave
every row of the database without a password. FR-025 requires encrypted backups and no document says
with which tool, key or place of the key.

## Where

`scripts/deliver-local.py`, `scripts/restore-drill.py`, `scripts/backup.py`,
`scripts/object_storage.py` and [deploy/local/README.md](../../deploy/local/README.md).

## When

Every backup taken from now on. It closes the backup part of the NFR-006 gap that
[DEC-022](DEC-022-audit-implementation-choices.md) and
[DEC-023](DEC-023-application-service-choices.md) record. Revisit before a deployment outside one developer machine, which
needs a key service, rotation and a second place for the copies.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with its
suggestion and to record the decisions. The table holds what Claude chose.

| Topic | Choice | Reason |
|---|---|---|
| Tool and cipher | GnuPG symmetric encryption with AES-256 | It is in the official PostgreSQL image, so there is no image to build or package to install; it also detects a changed file |
| Where it happens | `pg_dump` writes into `gpg` through a pipe | No plain dump reaches the volume |
| Image for dumps and restores | `postgres:17`, pinned by digest, the Debian image of the release the databases run | The Alpine image of the databases has no GnuPG |
| Key | One random key for each database, `<SERVICE>_BACKUP_KEY` in the Keychain, created like the other secrets; it reaches `gpg` on a file descriptor, never on a command line | A leaked key opens one service's backups; secrets stay where [DEC-013](DEC-013-factory-rules.md) puts them |
| Restore | The drill and the log check decrypt into a `tmpfs` first and restore only a file that decrypted without error | A changed file is refused before any row is restored |
| Dumps from before | Restored as they are; they leave by the same count and age rules | Rewriting them would add a second path that runs once |
| Names | `<time>-<label>.dump.gpg`; the object manifest keeps the name without both endings | The manifest still belongs to its dump |

### What the other backed-up files hold

| Files | Content | Encryption |
|---|---|---|
| Objects of `document` | Already encrypted by the service with data keys; the wrapped keys are in the database, so in the encrypted dump | By `document` |
| Signature files of `audit` | Hashes and signatures, no personal data | None |
| Object manifests | Object keys and hashes | None |

### Gaps that are not approved exceptions

| Requirement | Gap |
|---|---|
| Loss of the key | Without the Keychain entry the backups of that database cannot be read. No second copy of the key is made |
| Key rotation | A key is never replaced; there is no procedure to re-encrypt |
| Other machine | Backups stay in Docker volumes of the machine that runs the databases; losing the machine loses both |
| Keycloak | Its database is not backed up, as before |
| Existing schedule | A service delivered before this change has no backup key: its scheduled backup fails, and `BackupMissing` follows, until it is delivered again |
| Telemetry in transit | NFR-006 also covers traces and metrics; [DEC-037](DEC-037-telemetry-over-tls.md) closes this |
| Database and object volumes | NFR-006: the live volumes are still not encrypted by the stack; only the disk encryption of the machine covers them |

### User decision

On 2026-12-29 the user answered "Go ahead with your suggestion then record your decisions / Commit and
push to dev whenever each is done". The user can change any choice of the table.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| GnuPG from the Debian PostgreSQL image | Nothing to build; authenticated file format | A second PostgreSQL image of about 660 MB to pull | FR-025 |
| OpenSSL from the same image | No keyring directory | `openssl enc` does not detect a changed file | FR-025; integrity unmet |
| `age` in an image built here | Small tool, public keys | One more image to build, scan and update | FR-025 |
| Encrypted volume of the host | No change to the scripts | Depends on the machine's settings, which the repository cannot check | FR-025 not verifiable |

## Anti-patterns

- Writing a plain dump and encrypting it afterwards.
- Restoring from a pipe out of `gpg`: rows would be written before the check at the end of the file.
- One key for all databases.
- Putting a key on a command line or in a file of the repository.

## Verification

- `python3 scripts/test-backup.py`, `python3 scripts/test-restore-drill.py` and
  `python3 scripts/test-deliver-local.py` check that dumps are encrypted with the service's key, that
  no key is on a command line and that encrypted dumps expire.
- On 2026-12-30 a run against a throwaway PostgreSQL showed: the dump starts with a GnuPG packet and
  does not contain a marker row; the drill, the restore of the log check and the restore by hand
  succeed; a plain dump from before still restores; a wrong key and a changed file stop the drill; a
  failed `pg_dump` leaves no file. The script of that run is not part of the repository.
- `python3 scripts/restore-drill.py <name>` restores the newest dump of a delivered service.
