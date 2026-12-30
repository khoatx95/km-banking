#!/usr/bin/env python3
"""Back up a service of the local deployment, restore its objects, and schedule the backups
(DEC-013 K26 Q2).

Usage: python3 scripts/backup.py <service> [--if-older-than HOURS]
       python3 scripts/backup.py <service> --restore-objects <file>.manifest
       python3 scripts/backup.py <service> --schedule | --unschedule

A backup is a pg_dump of the database, encrypted with the service's backup key, and, for a service
with object storage, a copy of every object the database names, both in volumes of the deployment. The database and the object store must be
running. With --if-older-than, no backup is made while the newest dump is younger.

The last 5 are kept (DEC-013 K26 Q2). A service with "expireAfterDays" (PRD-003 FR-025, DEC-019 Q6)
keeps every backup until it is that old, and of its delivery backups at most the last 5; each run
removes what is due, and sends the time of the newest dump to Prometheus, which raises an alert when
there was no successful backup for 26 hours.

--restore-objects copies the objects of one backup back into the running store, creating the bucket
first; restore the database of the same name beforehand (services/<service>/RUNBOOK.md).

--schedule installs a macOS LaunchAgent for this user that looks every hour and backs up when the
newest dump is older than 23 hours, so backups are at most 24 hours apart while the machine is on and
Docker runs. A scheduled run also starts the restore drill when none passed for 30 days and sends the
time of the last passed one, for the alert after 40 days (PRD-003 NFR-008, DEC-036).
Delivery schedules it for a service whose backups expire. It logs to ~/Library/Logs/kbi-backup-<service>.log. --unschedule removes it.
"""
import argparse
import base64
from datetime import datetime, timezone
import importlib.util
import json
import os
from pathlib import Path
import plistlib
import shutil
import sys

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
import object_storage  # noqa: E402

spec = importlib.util.spec_from_file_location("deliver_local", REPO / "scripts/deliver-local.py")
deliver = importlib.util.module_from_spec(spec)
sys.modules.setdefault("deliver_local", deliver)
spec.loader.exec_module(deliver)

AGENTS = Path.home() / "Library/LaunchAgents"
LOGS = Path.home() / "Library/Logs"
EVERY_SECONDS = 3600
DUE_AFTER_HOURS = 23
DRILL_EVERY_DAYS = 30
DRILL_REPORTS = REPO / "build/reports/restore-drill"


class BackupError(Exception):
    pass


def secrets_of(sh, config):
    """The service's secrets from the environment or the Keychain; none is created here."""
    env = {}
    for name in config["secrets"]:
        value = os.environ.get(name) or sh.keychain_get(name)
        if not value:
            raise BackupError(f"no {name} in the environment or the Keychain (kbi-local/{name}); "
                              "deliver the service first")
        env[name] = value
    return env


def newest_taken(sh, database):
    """When the newest dump of the backups volume was written, in Unix seconds, or None without one."""
    command = ["docker", "run", "--rm", "--network", "none", "-v",
               f"{deliver.PROJECT}_{database['backups']}:/backups:ro", deliver.DATABASE_IMAGE, "sh", "-c",
               "ls -1t /backups/*.dump /backups/*.dump.gpg 2>/dev/null | head -n 1 | xargs -r stat -c %Y"]
    modified = sh.run(command).stdout.strip()
    return int(modified) if modified else None


def newest_age_hours(sh, database, now):
    """The age of the newest dump in the backups volume, or None without one."""
    taken = newest_taken(sh, database)
    return None if taken is None else (now.timestamp() - taken) / 3600


def metric(service, taken, now, name="kbi.backup.newest"):
    """The OTLP JSON body of a Unix time, by default of the newest dump; Prometheus adds the unit to the
    name, as in kbi_backup_newest_seconds."""
    attributes = [{"key": key, "value": {"stringValue": value}}
                  for key, value in (("service.name", service), ("service.namespace", "kbi"))]
    point = {"timeUnixNano": str(int(now.timestamp() * 1_000_000_000)), "asInt": str(taken)}
    return json.dumps({"resourceMetrics": [{"resource": {"attributes": attributes}, "scopeMetrics": [{
        "scope": {"name": "kbi.backup"},
        "metrics": [{"name": name, "unit": "s", "gauge": {"dataPoints": [point]}}]}]}]}).encode()


def report_newest(sh, service, database, say, now):
    """Sends the newest dump's time for the alert; a Prometheus that does not answer stops nothing."""
    taken = newest_taken(sh, database)
    if taken is not None:
        send(sh, service, metric(service, taken, now()), say)


def send(sh, service, body, say):
    url = f"https://127.0.0.1:{os.environ.get('PROMETHEUS_PORT', '19090')}/api/v1/otlp/v1/metrics"
    # The local authority that signed the certificate of Prometheus; without it nothing is sent.
    ca = os.environ.get("LOCAL_CA_CERT") or sh.keychain_get("LOCAL_CA_CERT")
    status = sh.post(url, body, base64.b64decode(ca).decode()) if ca else 0
    if status != 200:
        say(f"WARNING: {service}: Prometheus did not take the backup metric (status {status})")


def last_passed_drill(service):
    """When the last restore drill passed, in Unix seconds, from its report; None without one."""
    try:
        report = json.loads((DRILL_REPORTS / f"{service}.json").read_text(encoding="utf-8"))
        if report["result"] != "passed":
            return None
        return int(datetime.fromisoformat(report["checkedAt"]).timestamp())
    except (OSError, ValueError, KeyError):
        return None


def drill_if_due(service, sh=None, say=print, now=lambda: datetime.now(timezone.utc)):
    """Runs the restore drill when none passed for DRILL_EVERY_DAYS, so that a database is also drilled
    without a delivery (PRD-003 NFR-008), and sends the time of the last passed one for the alert."""
    sh = sh or deliver.Shell()
    passed = last_passed_drill(service)
    if passed is None or now().timestamp() - passed > DRILL_EVERY_DAYS * 86400:
        result = sh.run([sys.executable, str(REPO / "scripts/restore-drill.py"), service], check=False)
        say(result.stdout.strip())
        if result.returncode != 0:
            raise BackupError(f"the restore drill of {service} failed")
        passed = last_passed_drill(service)
    if passed is not None:
        send(sh, service, metric(service, passed, now(), "kbi.restore.drill.passed"), say)


def back_up(service, older_than=None, sh=None, say=print, now=lambda: datetime.now(timezone.utc)):
    sh = sh or deliver.Shell()
    config = deliver.SERVICES[service]
    try:
        if older_than is not None:
            age = newest_age_hours(sh, config["database"], now())
            if age is not None and age < older_than:
                return None
        saved = deliver.backup_all(sh, secrets_of(sh, config), config, "scheduled" if older_than else "manual")
        say(f"{now().isoformat(timespec='seconds')} {service}: backup {saved}")
        return saved
    finally:
        # Also after a failed or skipped backup: old backups still expire, and the alert sees the age.
        if config.get("expireAfterDays"):
            deliver.expire(sh, config)
            report_newest(sh, service, config["database"], say, now)


def restore_objects(service, manifest, sh=None, say=print):
    sh = sh or deliver.Shell()
    config = deliver.SERVICES[service]
    objects = config.get("objects")
    if not objects:
        raise BackupError(f"{service} has no object storage")
    env = secrets_of(sh, config)
    # Compose reads the whole file, so every service needs its variables.
    compose_env = deliver.ensure_secrets(sh, say)
    for name, other in deliver.SERVICES.items():
        compose_env[other["image"]] = sh.state(name).get("current", "scratch")
    deliver.provision_bucket(sh, compose_env, objects)
    count = object_storage.restore(sh, env, objects, f"{deliver.PROJECT}_{objects['network']}",
                                   f"{deliver.PROJECT}_{objects['backups']}", manifest,
                                   certs=deliver.store_certificates(objects))
    say(f"{service}: {count} object(s) restored from {manifest}")
    return count


def agent(service):
    return f"local.kbi.backup.{service}"


def agent_definition(service, path):
    """The LaunchAgent; launchd gives a job a bare PATH, so the current one is written into it."""
    log = str(LOGS / f"kbi-backup-{service}.log")
    return {
        "Label": agent(service),
        "ProgramArguments": [sys.executable, str(REPO / "scripts/backup.py"), service,
                             "--if-older-than", str(DUE_AFTER_HOURS)],
        "EnvironmentVariables": {"PATH": path},
        "StartInterval": EVERY_SECONDS,
        "RunAtLoad": True,
        "StandardOutPath": log,
        "StandardErrorPath": log,
    }


def schedule(service, sh=None, say=print, directory=AGENTS):
    sh = sh or deliver.Shell()
    if not shutil.which("docker"):
        raise BackupError("docker is not on PATH")
    directory.mkdir(parents=True, exist_ok=True)
    file = directory / f"{agent(service)}.plist"
    file.write_bytes(plistlib.dumps(agent_definition(service, os.environ["PATH"])))
    domain = f"gui/{os.getuid()}"
    sh.run(["launchctl", "bootout", f"{domain}/{agent(service)}"], check=False)
    sh.run(["launchctl", "bootstrap", domain, str(file)])
    say(f"{service}: backups scheduled ({file})")


def unschedule(service, sh=None, say=print, directory=AGENTS):
    sh = sh or deliver.Shell()
    sh.run(["launchctl", "bootout", f"gui/{os.getuid()}/{agent(service)}"], check=False)
    (directory / f"{agent(service)}.plist").unlink(missing_ok=True)
    say(f"{service}: no backups scheduled")


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("service", choices=sorted(n for n, c in deliver.SERVICES.items() if "database" in c))
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--if-older-than", type=float, metavar="HOURS")
    action.add_argument("--restore-objects", metavar="MANIFEST")
    action.add_argument("--schedule", action="store_true")
    action.add_argument("--unschedule", action="store_true")
    args = parser.parse_args(argv)
    try:
        if args.schedule:
            schedule(args.service)
        elif args.unschedule:
            unschedule(args.service)
        elif args.restore_objects:
            restore_objects(args.service, args.restore_objects)
        else:
            back_up(args.service, args.if_older_than)
            if args.if_older_than is not None:
                drill_if_due(args.service)
    except (BackupError, deliver.DeliveryError, object_storage.ObjectStorageError) as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
