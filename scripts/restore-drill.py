#!/usr/bin/env python3
"""Restore drill of a deployed service's database (STD-DB-09 backup and recovery, STD-REL-09 RPO
and RTO): restore a backup, check what came back, measure, and leave nothing behind.

Usage: python3 scripts/restore-drill.py <service> [--backup <file>.dump] [--image <image>]

Needs the local deployment (deploy/local/compose.yaml) with the service's database running. In a
one-off container of the database image on the database's internal network, with the backups
volume mounted read-only:

1. Restores the backup (the newest in the volume, or --backup) into the scratch database
   `<database>_restore_drill` with the RUNBOOK's command
   (`pg_restore --clean --if-exists --single-transaction --exit-on-error`).
2. Checks the restored copy: it has a Flyway history, that history is the start of the live one
   (the live release can migrate it forward), the runtime role keeps its grants, and the runtime role
   reads the same number of rows from each granted table as the owner.
3. Round trip of the live database: takes a fingerprint of it, dumps it like delivery does
   (`pg_dump -Fc`), restores the dump into `<database>_restore_check` and compares the fingerprints:
   Flyway history, constraint and index definitions, grants to the runtime role, and the row count
   and content digest of every table. Writes between the two fingerprints of the live database
   repeat the drill, at most 3 times.
4. For a service with object storage: restores the backup's object manifest into an empty
   store of its own and checks that every object the restored database names is there with its
   digest.
5. Measures the recovery point (the backup's age: what a restore now would lose) and the recovery
   time (the restore's duration; starting the service is not included).
6. Drops both scratch databases, also when a step fails.
7. For a service with "expireAfterDays": a backup older than that fails, because it must not be there
   (PRD-003 AC-017).
8. For a service with "restoreCheck": restores the backup into `<database>_restore_chain` and runs
   the service's own check of its log there, in a one-off container of --image (default: the deployed
   image) with the signature copies of the backups volume, then drops the database (AC-017). It needs
   the platform and every secret, as delivery does.

The report goes to build/reports/restore-drill/<service>.json. Passwords come from the environment
(as scripts/deliver-local.py passes them) or the Keychain (`kbi-local/<NAME>`) and reach the
container as environment variables, never on a command line.

Exit codes: 0 the drill passed; 1 it failed or could not run.
"""
from datetime import datetime, timezone
import importlib.util
import json
import os
from pathlib import Path
import re
import sys

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
import object_storage  # noqa: E402

REPORTS = REPO / "build/reports/restore-drill"
ATTEMPTS = 3
IDENTIFIER = re.compile(r"^[a-z][a-z0-9_]*$")
BACKUP_NAME = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]*\.dump(\.gpg)?$")
SCRATCH = ("_restore_drill", "_restore_check")
CHAIN = "_restore_chain"
CHECK_PREFIX = "restore-check|"

spec = importlib.util.spec_from_file_location("deliver_local", REPO / "scripts/deliver-local.py")
deliver = importlib.util.module_from_spec(spec)
sys.modules.setdefault("deliver_local", deliver)
spec.loader.exec_module(deliver)


class DrillError(Exception):
    pass


def fingerprint_sql(runtime):
    """One `kind|key|value` line per Flyway migration, constraint, index, runtime grant and table.

    A constraint is compared without casts, parentheses and spaces: PostgreSQL re-parses a restored
    `varchar in (...)` check into another cast layout with the same meaning
    (`(ARRAY['A'::character varying])::text[]` becomes `ARRAY[('A'::character varying)::text]`)."""
    table_query = ("select table_schema, table_name from information_schema.tables "
                   "where table_schema = 'public' and table_type = 'BASE TABLE'")
    scalar = "(xpath('/row/c/text()', query_to_xml(format({query}, table_schema, table_name), false, true, '')))[1]::text"
    return f"""
select 'flyway', installed_rank::text, version || ':' || checksum from flyway_schema_history where success
union all
select 'constraint', c.conrelid::regclass::text || '.' || c.conname,
  md5(regexp_replace(regexp_replace(pg_get_constraintdef(c.oid), '::[a-z ]+(\\[\\])?', '', 'g'), '[() ]', '', 'g'))
  from pg_constraint c join pg_namespace n on n.oid = c.connamespace where n.nspname = 'public'
union all
select 'index', indexname::text, md5(indexdef) from pg_indexes where schemaname = 'public'
union all
select 'grant', table_name || ':' || privilege_type, 'granted' from information_schema.role_table_grants
  where table_schema = 'public' and grantee = '{runtime}'
union all
select 'rows', table_name::text, {scalar.format(query="'select count(*) as c from %I.%I'")} from ({table_query}) t
union all
select 'digest', table_name::text,
  {scalar.format(query="'select md5(coalesce(string_agg(r::text, '''' order by r::text), '''')) as c from %I.%I r'")}
  from ({table_query}) t
"""


def object_rows(objects):
    """Shell lines that print `artifact|<key>|<digest>` for each object the restored copy names."""
    if not objects:
        return ""
    if not IDENTIFIER.match(objects["table"]) or set('"$`\\') & set(objects["listing"]):
        raise DrillError("unexpected characters in the object listing")
    exists = f"select to_regclass('public.{objects['table']}') is not null"
    return (f'if [ "$(psql -X $H -d "$drill" -qtAc "{exists}")" = t ]; then\n'
            f'  psql -X $H -d "$drill" -v ON_ERROR_STOP=1 -qtAc "{objects["listing"]}" '
            "| sed 's/^\\([^ ]*\\) /artifact|\\1|/'\n"
            "fi\n")


def script(database, backup, objects=None):
    """The drill inside the container. Names are checked identifiers; passwords stay in the environment."""
    for key in ("container", "name", "owner", "runtime"):
        if not IDENTIFIER.match(database[key].replace("-", "_")):
            raise DrillError(f"unexpected database {key}: {database[key]!r}")
    if backup is not None and not BACKUP_NAME.match(backup):
        raise DrillError(f"unexpected backup name: {backup!r}")
    name, runtime = database["name"], database["runtime"]
    newest = "$(ls -1t /backups/*.dump /backups/*.dump.gpg 2>/dev/null | head -n 1)"
    chosen = f"/backups/{backup}" if backup else newest
    sql = fingerprint_sql(runtime).replace("'", "'\\''")
    return f"""set -eu
H="-h {database['container']} -U {database['owner']}"
export PGOPTIONS="-c client_min_messages=warning"
live={name}; drill={name}{SCRATCH[0]}; copy={name}{SCRATCH[1]}
now() {{ cut -d' ' -f1 /proc/uptime; }}
since() {{ awk -v a="$1" -v b="$(now)" 'BEGIN {{ printf "%.2f", b - a }}'; }}
cleanup() {{
  for db in "$drill" "$copy"; do psql -X $H -d "$live" -qtAc "drop database if exists $db" >/dev/null 2>&1 || true; done
  rm -f /tmp/live.dump /tmp/restorable.dump
}}
trap cleanup EXIT
fingerprint() {{ psql -X $H -d "$1" -v ON_ERROR_STOP=1 -qtA -c '{sql}' | sed "s/^/$2|/"; }}
backup="{chosen}"
if [ -z "$backup" ] || [ ! -f "$backup" ]; then echo "error|backup|no backup to restore in the volume"; exit 3; fi
echo "backup|file|$(basename "$backup")"
echo "backup|modified|$(stat -c %Y "$backup")"
echo "backup|bytes|$(stat -c %s "$backup")"
for db in "$drill" "$copy"; do
  psql -X $H -d "$live" -qtAc "drop database if exists $db" >/dev/null
  psql -X $H -d "$live" -qtAc "create database $db owner {database['owner']}" >/dev/null
done
start=$(now)
{deliver.decrypt_lines()}pg_restore $H --clean --if-exists --single-transaction --exit-on-error -d "$drill" "$restorable"
echo "time|restore|$(since "$start")"
fingerprint "$drill" restored
{object_rows(objects)}for table in $(psql -X $H -d "$drill" -qtAc "select table_name from information_schema.role_table_grants \\
    where table_schema = 'public' and grantee = '{runtime}' and privilege_type = 'SELECT' order by 1"); do
  echo "runtime|$table|$(PGPASSWORD="$RUNTIME_PASSWORD" psql -X -h {database['container']} -U {runtime} -d "$drill" \\
    -qtAc "select count(*) from $table")"
done
fingerprint "$live" live-before
start=$(now)
pg_dump $H -Fc -f /tmp/live.dump "$live"
echo "time|dump|$(since "$start")"
start=$(now)
pg_restore $H --clean --if-exists --single-transaction --exit-on-error -d "$copy" /tmp/live.dump
echo "time|round-trip-restore|$(since "$start")"
fingerprint "$copy" copy
fingerprint "$live" live-after
"""


def parse(output):
    """`section|key|value` lines into {section: {key: value}}; other lines are ignored."""
    sections = {}
    for line in output.splitlines():
        parts = line.split("|", 3)
        if len(parts) == 4:
            section, kind, key, value = parts
            sections.setdefault(section, {})[f"{kind}:{key}"] = value
        elif len(parts) == 3:
            sections.setdefault(parts[0], {})[parts[1]] = parts[2]
    return sections


def of_kind(fingerprint, kind):
    return {key.split(":", 1)[1]: value for key, value in fingerprint.items() if key.startswith(f"{kind}:")}


def differences(expected, actual):
    keys = sorted(set(expected) | set(actual))
    return [f"{key}: {expected.get(key, 'missing')} != {actual.get(key, 'missing')}"
            for key in keys if expected.get(key) != actual.get(key)]


def problems(sections):
    """What the drill found wrong, from the parsed output of one attempt."""
    found = []
    restored, live = sections.get("restored", {}), sections.get("live-after", {})
    history = [of_kind(restored, "flyway")[rank] for rank in sorted(of_kind(restored, "flyway"), key=int)]
    live_history = [of_kind(live, "flyway")[rank] for rank in sorted(of_kind(live, "flyway"), key=int)]
    if not history:
        found.append("the restored backup has no Flyway history")
    elif live_history[:len(history)] != history:
        found.append(f"the restored backup's Flyway history {history} is not the start of the live one {live_history}")
    if not of_kind(restored, "grant"):
        found.append("the runtime role has no grants in the restored backup")
    rows, readable = of_kind(restored, "rows"), sections.get("runtime", {})
    if not readable:
        found.append("the runtime role can read no table of the restored backup")
    for table, count in sorted(readable.items()):
        if rows.get(table) != count:
            found.append(f"the runtime role reads {count} rows from {table}, the owner {rows.get(table)}")
    changed = differences(live, sections.get("copy", {}))
    if changed:
        found.append("the dumped and restored live database differs from the live one: " + "; ".join(changed[:5]))
    return found


def object_drill(sh, objects, sections):
    """Restores the objects of the drilled backup into an empty store; returns (restored, problems)."""
    named = sections.get("artifact", {})
    if not objects or not named:
        return 0, []
    try:
        manifest = object_storage.manifest_name(sections.get("backup", {}).get("file", ""))
        restored = object_storage.drill(sh, objects, f"{deliver.PROJECT}_{objects['backups']}", manifest)
    except object_storage.ObjectStorageError as error:
        return 0, [str(error)]
    missing = sorted(key for key, digest in named.items() if restored.get(key) != digest)
    if missing:
        return len(restored), [f"{len(missing)} object(s) the database names were not restored: "
                               + ", ".join(missing[:5])]
    return len(restored), []


def chain_script(database, backup, action):
    """Creates the scratch database of the log check and restores the backup into it, or drops it."""
    name, live = database["name"] + CHAIN, database["name"]
    start = (f'set -eu\nH="-h {database["container"]} -U {database["owner"]}"\n'
             f'psql -X $H -d {live} -qtAc "drop database if exists {name}"\n')
    if action == "drop":
        return start
    return start + (f'psql -X $H -d {live} -qtAc "create database {name} owner {database["owner"]}"\n'
                    f'backup="/backups/{backup}"\n' + deliver.decrypt_lines()
                    + f'pg_restore $H --clean --if-exists --single-transaction --exit-on-error -d {name} '
                    '"$restorable"\n')


def check_message(output):
    """The fields of the last `restore-check|...` message of the service's JSON log lines."""
    found = None
    for line in output.splitlines():
        try:
            message = json.loads(line).get("message")
        except (json.JSONDecodeError, AttributeError):
            continue
        if isinstance(message, str) and message.startswith(CHECK_PREFIX):
            found = message.removeprefix(CHECK_PREFIX).split("|")
    return found


def chain_check(sh, service, config, env, backup, taken_at, image, say):
    """Runs the service's check of its restored log; returns (position checked to, problems)."""
    database, check = config["database"], config["restoreCheck"]
    if not BACKUP_NAME.match(backup or ""):
        raise DrillError(f"unexpected backup name: {backup!r}")
    image = image or sh.state(service).get("current")
    if not image:
        return None, ["no image to check the restored log with: deliver the service or pass --image"]
    # Compose reads the whole file, so it needs every service's variables.
    compose_env = deliver.ensure_secrets(sh, say)
    for name, other in deliver.SERVICES.items():
        compose_env[other["image"]] = sh.state(name).get("current", "scratch")
    compose_env[config["image"]] = image

    def database_container(action):
        return ["docker", "run", "--rm", "--network", f"{deliver.PROJECT}_{database['network']}",
                "-e", "PGPASSWORD", "-e", "BACKUP_KEY", "--tmpfs", "/tmp",
                "-v", f"{deliver.PROJECT}_{database['backups']}:/backups:ro",
                deliver.BACKUP_IMAGE, "sh", "-c", chain_script(database, backup, action)]

    variables = {check["urlVariable"]: check["url"].format(database=database["name"] + CHAIN),
                 **check.get("environment", {})}
    command = ["docker", "compose", "-f", str(deliver.COMPOSE), "run", "--rm", "--no-deps", "-T",
               "-v", f"{deliver.PROJECT}_{database['backups']}:/backups:ro"]
    for name, value in variables.items():
        command += ["-e", f"{name}={value}"]
    # The class is named, so a release without the check fails at once instead of starting the service.
    command += ["--entrypoint", "/opt/java/bin/java", service, "-cp", f"/app/{service}.jar", check["main"], taken_at]
    try:
        result = sh.run(database_container("restore"), env=env, check=False)
        if result.returncode != 0:
            return None, [f"the restore for the log check failed: {(result.stderr or result.stdout).strip()[-600:]}"]
        result = sh.run(command, env=compose_env, check=False)
    finally:
        sh.run(database_container("drop"), env=env, check=False)
    message = check_message(result.stdout)
    if result.returncode == 0 and message and message[0] == "passed":
        return int(message[1]), []
    if result.returncode != 0 and message and message[0] == "failed":
        return None, [f"the restored log failed its check at position {message[1]}: {message[2]}"]
    return None, [f"the check of the restored log did not run ({result.returncode}): "
                  f"{(result.stderr or result.stdout).strip()[-600:]}"]


def number(value):
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def report(service, sections, attempts, found, now, objects=0, checked_to=None):
    backup, times = sections.get("backup", {}), sections.get("time", {})
    restored = sections.get("restored", {})
    modified = number(backup.get("modified"))
    return {
        "service": service,
        "checkedAt": now.isoformat(timespec="seconds"),
        "result": "failed" if found else "passed",
        "problems": found,
        "attempts": attempts,
        "backup": {
            "file": backup.get("file"),
            "bytes": int(backup["bytes"]) if backup.get("bytes", "").isdigit() else None,
            "takenAt": datetime.fromtimestamp(modified, timezone.utc).isoformat(timespec="seconds")
            if modified is not None else None,
        },
        # Recovery point: what restoring this backup now would lose. Recovery time: the restore alone.
        "recoveryPointSeconds": round(now.timestamp() - modified) if modified is not None else None,
        "recoveryTimeSeconds": number(times.get("restore")),
        "roundTrip": {"dumpSeconds": number(times.get("dump")), "restoreSeconds": number(times.get("round-trip-restore"))},
        "flyway": [of_kind(restored, "flyway")[rank] for rank in sorted(of_kind(restored, "flyway"), key=int)],
        "objectsRestored": objects,
        "logCheckedTo": checked_to,
        "rows": {table: int(count) for table, count in sorted(of_kind(restored, "rows").items()) if count.isdigit()},
    }


def secret(sh, name):
    value = os.environ.get(name) or sh.keychain_get(name)
    if not value:
        raise DrillError(f"no {name} in the environment or the Keychain (kbi-local/{name})")
    return value


def drill(service, backup=None, sh=None, say=print, now=lambda: datetime.now(timezone.utc), image=None):
    sh = sh or deliver.Shell()
    databases = [name for name, config in deliver.SERVICES.items() if "database" in config]
    if service not in databases:
        raise DrillError(f"unknown service {service}; with a database: {', '.join(databases)}")
    config = deliver.SERVICES[service]
    database = config["database"]
    objects = config.get("objects")
    env = {"PGPASSWORD": secret(sh, database["ownerSecret"]), "RUNTIME_PASSWORD": secret(sh, database["runtimeSecret"]),
           "BACKUP_KEY": secret(sh, database["backupKeySecret"])}
    command = ["docker", "run", "--rm", "--network", f"{deliver.PROJECT}_{database['network']}",
               "-e", "PGPASSWORD", "-e", "RUNTIME_PASSWORD", "-e", "BACKUP_KEY", "--tmpfs", "/tmp",
               "-v", f"{deliver.PROJECT}_{database['backups']}:/backups:ro", deliver.BACKUP_IMAGE,
               "sh", "-c", script(database, backup, objects)]
    for attempt in range(1, ATTEMPTS + 1):
        result = sh.run(command, env=env, check=False)
        sections = parse(result.stdout)
        if result.returncode != 0:
            reason = sections.get("error", {}).get("backup") or (result.stderr or result.stdout).strip()[-600:]
            found = [f"the drill stopped ({result.returncode}): {reason}"]
            break
        live_changed = sections.get("live-before") != sections.get("live-after")
        found = problems(sections)
        if not live_changed or attempt == ATTEMPTS:
            if live_changed:
                found.append(f"the live database changed during each of {ATTEMPTS} attempts; the round trip is unproven")
            break
        say(f"  the live database changed during attempt {attempt}; repeating the drill")
    restored, checked_to = 0, None
    if not found:
        restored, found = object_drill(sh, objects, sections)
    modified = number(sections.get("backup", {}).get("modified"))
    days = config.get("expireAfterDays")
    if days and modified is not None and now().timestamp() - modified > days * 86400:
        found = found + [f"the backup is older than {days} days and must not be kept (PRD-003 FR-025)"]
    if not found and config.get("restoreCheck"):
        if modified is None:
            found = ["the backup's time is unknown, so its log cannot be checked"]
        else:
            taken_at = datetime.fromtimestamp(modified, timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
            checked_to, found = chain_check(sh, service, config, {"PGPASSWORD": env["PGPASSWORD"]},
                                            sections["backup"].get("file"), taken_at, image, say)
    outcome = report(service, sections, attempt, found, now(), restored, checked_to)
    REPORTS.mkdir(parents=True, exist_ok=True)
    (REPORTS / f"{service}.json").write_text(json.dumps(outcome, indent=2) + "\n", encoding="utf-8")
    return outcome


def main(argv):
    args = argv[1:]
    usage = "Usage: python3 scripts/restore-drill.py <service> [--backup <file>.dump] [--image <image>]"
    options = {}
    for option in ("--backup", "--image"):
        if option in args:
            index = args.index(option)
            if index + 1 >= len(args):
                print(usage, file=sys.stderr)
                return 1
            options[option] = args[index + 1]
            del args[index:index + 2]
    if len(args) != 1:
        print(usage, file=sys.stderr)
        return 1
    try:
        outcome = drill(args[0], options.get("--backup"), image=options.get("--image"))
    except (DrillError, deliver.DeliveryError) as error:
        print(f"ERROR: {error}")
        return 1
    backup_info = outcome["backup"]
    print(f"Restore drill of {args[0]}: {outcome['result']} ({outcome['attempts']} attempt(s)), "
          f"backup {backup_info['file']} taken {backup_info['takenAt']}")
    print(f"  recovery point {outcome['recoveryPointSeconds']} s, recovery time {outcome['recoveryTimeSeconds']} s "
          f"(restore only); round trip: dump {outcome['roundTrip']['dumpSeconds']} s, "
          f"restore {outcome['roundTrip']['restoreSeconds']} s")
    print(f"  rows: {outcome['rows']}; objects restored: {outcome['objectsRestored']}")
    if outcome["logCheckedTo"] is not None:
        print(f"  restored log verified up to position {outcome['logCheckedTo']}")
    for problem in outcome["problems"]:
        print(f"ERROR: {problem}")
    print(f"Report: {(REPORTS / (args[0] + '.json')).relative_to(REPO)}")
    return 1 if outcome["problems"] else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
