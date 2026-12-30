#!/usr/bin/env python3
"""Self-test of backup and restore with object storage (scripts/object_storage.py and backup.py, the
object part of restore-drill.py and deliver-local.py; DEC-013 K26 Q2), with Docker,
launchd and the Keychain replaced by a fake.

- The generated scripts are valid sh; credentials are never on a command line; only well-formed keys,
  digests and manifest names reach a script.
- A backup dumps the database first and lists the objects from it; a failed object backup fails.
- The drill restores into an empty store with no network and fails when an object the database names
  is missing or has another digest.
- A scheduled run does nothing while the newest backup is young; the LaunchAgent runs hourly.
- A service whose backups expire (PRD-003 FR-025): the expiry script, run on real files, removes every
  dump and manifest past 35 days, keeps at most 5 delivery dumps and every younger daily one, and no
  object another manifest names; a run that makes no backup still expires and reports the newest
  dump; the alert rule fires, by promtool, after 26 hours without one or without any.
"""
import base64
from datetime import datetime, timezone
import importlib.util
import json
import os
from pathlib import Path
import plistlib
import shutil
import subprocess
import sys
import tempfile
import time
from unittest.mock import patch

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
import object_storage as storage  # noqa: E402


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, REPO / "scripts" / file)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


deliver = load("deliver_local", "deliver-local.py")
drill = load("restore_drill", "restore-drill.py")
backup = load("kbi_backup", "backup.py")


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


def refused(action, error, message):
    try:
        action()
    except error as raised:
        return str(raised)
    raise AssertionError(message)


# A fixture service: no real service needs to exist for backup and restore to be tested.
CONFIG = {
    "image": "DEMO_IMAGE",
    "secrets": {"DEMO_DB_PASSWORD": "password", "DEMO_DB_RUNTIME_PASSWORD": "password", "DEMO_BACKUP_KEY": "password",
                "DEMO_STORE_ACCESS_KEY": "password", "DEMO_STORE_SECRET_KEY": "password"},
    "settings": {},
    "health": "http://127.0.0.1:18080/actuator/health",
    "smoke": ["http://127.0.0.1:18080/actuator/health/readiness"],
    "database": {"container": "demo-db", "name": "demo", "owner": "demo", "ownerSecret": "DEMO_DB_PASSWORD",
                 "runtime": "demo_app", "runtimeSecret": "DEMO_DB_RUNTIME_PASSWORD", "backups": "demo-db-backups",
                 "network": "demo-data", "backupKeySecret": "DEMO_BACKUP_KEY"},
    "objects": {"container": "demo-store", "port": "8333", "bucket": "demo-artifacts",
                "image": "chrislusf/seaweedfs:4.59@sha256:"
                         "99e4fa17c0e5e449e75faa67957a6216b4c342f9c5ab868474c25d5f028c3aef",
                "network": "demo-objects", "backups": "demo-store-backups",
                "accessKey": "DEMO_STORE_ACCESS_KEY", "secretKey": "DEMO_STORE_SECRET_KEY",
                "table": "artifact",
                "listing": "select 'projects/' || project_id || '/artifacts/' || id || ' ' || sha256 "
                           "from artifact order by 1"},
}
# Each script loads its own copy of deliver-local.py, so each copy gets the fixture.
for module in (deliver, drill.deliver, backup.deliver):
    module.SERVICES["demo"] = CONFIG
OBJECTS = CONFIG["objects"]
# Compose reads the whole file, so the secrets of every service are in the Keychain.
SECRETS = {name: f"value-of-{index}"
           for index, name in enumerate([name for config in deliver.SERVICES.values() for name in config["secrets"]]
                                        + list(deliver.platform_local.SECRETS))}
ID = "0b0e2c6e-1111-4222-8333-944445555666"
KEY = f"projects/{ID}/artifacts/{ID}"
DIGEST = "a" * 64
# The local authority's certificate, as the Keychain holds it: Base64 of the PEM text.
SECRETS["LOCAL_CA_CERT"] = base64.b64encode(b"the local authority").decode()
DUMP = "20261222T120000Z-manual.dump.gpg"


class FakeShell:
    def __init__(self, listing=f"{KEY} {DIGEST}", present="t", objects_status=0, output="", modified=""):
        self.commands, self.envs, self.inputs = [], [], []
        self.listing, self.present, self.objects_status = listing, present, objects_status
        self.output, self.modified = output, modified
        self.posts, self.authorities = [], []

    def run(self, command, env=None, input=None, check=True):
        self.commands.append(list(command))
        self.envs.append(dict(env or {}))
        self.inputs.append(input or "")
        out, code = self.output, 0
        if input and "to_regclass" in input:
            out = self.present
        elif input == OBJECTS["listing"]:
            out = self.listing
        elif OBJECTS["image"] in command:
            code = self.objects_status
        elif command[-1].startswith("ls -1t /backups/*.dump"):
            out = self.modified
        if check and code:
            raise deliver.DeliveryError("failed")
        return subprocess.CompletedProcess(command, code, out, "")

    def keychain_get(self, name):
        return SECRETS.get(name)

    def post(self, url, body, ca=None):
        self.posts.append((url, json.loads(body)))
        self.authorities.append(ca)
        return 200

    def state(self, service):
        return {"current": "localhost:5005/kbi/demo@sha256:" + "c" * 64}


def secret_free(sh):
    return not any(value in str(argument) for command in sh.commands for argument in command
                   for value in SECRETS.values())


def valid_sh(script):
    result = subprocess.run(["sh", "-n", "-c", script], capture_output=True, text=True)
    expect(result.returncode == 0, f"valid sh: {result.stderr}\n{script}")


# The scripts.
for script in (storage.backup_script(OBJECTS, "a.manifest"), storage.restore_script(OBJECTS, "a.manifest"),
               storage.drill_script(OBJECTS, "a.manifest"), storage.bucket_script(OBJECTS),
               drill.script(CONFIG["database"], None, OBJECTS)):
    valid_sh(script)
expect("--aws-sigv4" in storage.CLIENT and "-K /tmp/curlrc" in storage.CLIENT,
       "curl signs requests and reads the credentials from a file")
expect("sha256sum -c" in storage.backup_script(OBJECTS, "a.manifest"), "each copy is checked against its digest")
expect(f"tail -n +{deliver.BACKUPS_KEPT + 1}" in storage.backup_script(OBJECTS, "a.manifest")
       and storage.MANIFESTS_KEPT == deliver.BACKUPS_KEPT, "as many manifests as dumps are kept")
expect(storage.manifest_name(DUMP) == "20261222T120000Z-manual.manifest", "a manifest carries the dump's name")
for unsafe in ("x y.dump", "../x.dump", "x;rm.dump"):
    refused(lambda: storage.manifest_name(unsafe), storage.ObjectStorageError, f"{unsafe} is refused")
for unsafe in (f"{KEY}; rm -rf / {DIGEST}", f"{KEY} {DIGEST[:-1]}", "projects/../x " + DIGEST):
    refused(lambda: storage.entries(unsafe), storage.ObjectStorageError, f"{unsafe} is refused")

# Backup: the dump first, then the objects the database names.
sh = FakeShell()
saved = deliver.backup_all(sh, SECRETS, CONFIG, "manual")
expect(saved.endswith("-manual.dump.gpg") and "pg_dump" in sh.commands[0][-1], "the database is dumped first")
expect("| gpg " in sh.commands[0][-1] and "--cipher-algo AES256" in sh.commands[0][-1]
       and sh.envs[0].get("BACKUP_KEY") == SECRETS["DEMO_BACKUP_KEY"], "the dump is encrypted with the service's key")
expect(storage.manifest_name("20261222T120000Z-manual.dump") == storage.manifest_name(DUMP),
       "a dump from before encryption has the same manifest name")
copy = sh.commands[-1]
expect(OBJECTS["image"] in copy and sh.inputs[-1] == f"{KEY} {DIGEST}\n", "the listed objects are copied")
expect("kbi-local_demo-objects" in copy and "kbi-local_demo-store-backups:/backups" in copy,
       "on the store's network into its backups volume")
expect(saved.removesuffix(".dump.gpg") in copy[-1], "the manifest belongs to the dump")
expect(secret_free(sh), "no secret on a command line")

sh = FakeShell(present="f")
deliver.backup_all(sh, SECRETS, CONFIG, "manual")
expect(sh.inputs[-1] == "" and not any(entry == OBJECTS["listing"] for entry in sh.inputs),
       "before the schema has artifacts, the backup holds none")

message = refused(lambda: deliver.backup_all(FakeShell(objects_status=4, output="error|objects|missing\n"),
                                             SECRETS, CONFIG, "manual"),
                  deliver.DeliveryError, "a failed object backup fails the backup")
expect("missing" in message, message)


# A service's files are copied after the dump, read-only and without a network, never over a copy.
sh = FakeShell()
deliver.backup_all(sh, SECRETS, CONFIG | {"files": "demo-signatures"}, "manual")
files = sh.commands[-1]
expect("kbi-local_demo-signatures:/files:ro" in files and "kbi-local_demo-db-backups:/backups" in files
       and files[files.index("--network") + 1] == "none" and files[-1] == deliver.COPY_NEW_FILES,
       "the files are copied into the backups volume")


# The drill.
def drilled(result_lines, named, status=0):
    sections = {"backup": {"file": DUMP}, "artifact": named}
    sh = FakeShell(objects_status=status, output=result_lines)
    return drill.object_drill(sh, OBJECTS, sections), sh


(count, found), sh = drilled(f"object|{KEY}|{DIGEST}\n", {KEY: DIGEST})
expect(count == 1 and not found, f"a restored object passes: {found}")
command = sh.commands[0]
expect(command[command.index("--network") + 1] == "none", "the drill's store has no network")
expect("kbi-local_demo-store-backups:/backups:ro" in command, "the backups are read-only")
expect("20261222T120000Z-manual.manifest" in command[-1], "the manifest of the drilled dump is restored")
(_, found), _ = drilled("", {KEY: DIGEST})
expect("were not restored" in found[0], f"a missing object fails: {found}")
(_, found), _ = drilled(f"object|{KEY}|{'b' * 64}\n", {KEY: DIGEST})
expect("were not restored" in found[0], f"another digest fails: {found}")
(_, found), _ = drilled("error|objects|no manifest x\n", {KEY: DIGEST}, status=3)
expect("no manifest x" in found[0], f"a missing manifest fails: {found}")
(count, found), sh = drilled("", {})
expect(count == 0 and not found and not sh.commands, "a database that names no object needs no store")
parsed = drill.parse(f"artifact|{KEY}|{DIGEST}\n")
expect(parsed["artifact"] == {KEY: DIGEST}, f"the database's object lines are read: {parsed}")
sed = drill.object_rows(OBJECTS).split("| sed ")[1].split("\n")[0]
piped = subprocess.run(["sh", "-c", f"printf '%s\\n' '{KEY} {DIGEST}' | sed {sed}"], capture_output=True, text=True)
expect(piped.stdout.strip() == f"artifact|{KEY}|{DIGEST}", f"listing lines become drill lines: {piped.stdout}")

# Restore into the running store.
with patch.dict("os.environ", {}, clear=False), patch.object(deliver, "ensure_secrets", lambda sh, say: dict(SECRETS)):
    for name in SECRETS:
        os.environ.pop(name, None)
    sh = FakeShell(output=f"object|{KEY}|{DIGEST}\n")
    expect(backup.restore_objects("demo", "a.manifest", sh=sh, say=lambda _: None) == 1, "objects are restored")
    expect(secret_free(sh), "no secret on a command line")
    expect(any("s3.bucket.create" in str(part) for command in sh.commands for part in command),
           "the bucket is created first")
    refused(lambda: backup.restore_objects("demo", "a b.manifest", sh=FakeShell(), say=lambda _: None),
            storage.ObjectStorageError, "an unsafe manifest name is refused")

    # A scheduled run.
    now = datetime(2026, 12, 22, 12, 0, tzinfo=timezone.utc)
    young, old = str(int(now.timestamp()) - 3600), str(int(now.timestamp()) - 24 * 3600)
    sh = FakeShell(modified=young)
    expect(backup.back_up("demo", 23, sh=sh, say=lambda _: None, now=lambda: now) is None and len(sh.commands) == 1,
           "a young backup is left alone")
    for modified in (old, ""):
        saved = backup.back_up("demo", 23, sh=FakeShell(modified=modified), say=lambda _: None, now=lambda: now)
        expect(saved and saved.endswith("-scheduled.dump.gpg"), f"an old or missing backup is renewed: {saved}")
    with patch.object(FakeShell, "keychain_get", lambda self, name: None):
        refused(lambda: backup.back_up("demo", sh=FakeShell()), backup.BackupError,
                "a missing secret is reported, not created")

directory = Path(tempfile.mkdtemp(prefix="kbi agents "))
try:
    sh = FakeShell()
    with patch.object(shutil, "which", lambda name: "/usr/local/bin/docker"):
        backup.schedule("demo", sh=sh, say=lambda _: None, directory=directory)
    file = directory / "local.kbi.backup.demo.plist"
    agent = plistlib.loads(file.read_bytes())
    expect(agent["StartInterval"] == 3600 and agent["RunAtLoad"] is True, "looks every hour and at login")
    expect(agent["ProgramArguments"][-3:] == ["demo", "--if-older-than", "23"], "backs up before 24 hours pass")
    expect(secret_free(sh) and not any(value in file.read_text() for value in SECRETS.values()),
           "the agent holds no secret")
    expect(sh.commands[-1][:2] == ["launchctl", "bootstrap"], "the agent is loaded")
    backup.unschedule("demo", sh=sh, say=lambda _: None, directory=directory)
    expect(not file.exists() and sh.commands[-1][:2] == ["launchctl", "bootout"], "and can be removed")
finally:
    shutil.rmtree(directory, ignore_errors=True)

# Expiry by age, run on real files: days old -> name.
directory = Path(tempfile.mkdtemp(prefix="kbi-expiry-"))
try:
    dumps, store = directory / "backups", directory / "objects"
    (dumps / "files").mkdir(parents=True)
    (store / "objects").mkdir(parents=True)

    def aged(path, days, text=""):
        path.write_text(text)
        os.utime(path, (time.time() - days * 86400,) * 2)

    for day in range(1, 9):
        aged(dumps / f"d{day}-before-0.{9 - day}.0.dump", day)
    for day in (2, 20, 34, 35, 60):
        aged(dumps / f"d{day}-scheduled.dump", day)
    for day in (3, 36):
        aged(dumps / f"e{day}-scheduled.dump.gpg", day)
    aged(dumps / "e36-manual.part", 36)
    aged(dumps / "d40-before-0.0.1.dump", 40)
    aged(dumps / "files/2026-01-01.json", 90)
    shared, old, fresh = "a" * 64, "b" * 64, "c" * 64
    aged(store / "young.manifest", 1, f"k1 {shared}\n")
    aged(store / "running.manifest.part", 0, f"k3 {fresh}\n")
    aged(store / "old.manifest", 36, f"k1 {shared}\nk2 {old}\n")
    for digest in (shared, old, fresh):
        aged(store / "objects" / digest, 36)
    expiry = deliver.expiry_script(35).replace("/backups", str(dumps)).replace("/objects ]", f"{store} ]") \
        .replace("cd /objects", f"cd {store}")
    result = subprocess.run(["sh", "-c", expiry], capture_output=True, text=True)
    expect(result.returncode == 0, f"the expiry script runs: {result.stderr}")
    kept = sorted(path.name for path in dumps.glob("*.dump"))
    expect(kept == sorted([f"d{day}-before-0.{9 - day}.0.dump" for day in range(1, 6)]
                          + [f"d{day}-scheduled.dump" for day in (2, 20, 34)]),
           f"5 delivery dumps and the daily ones younger than 35 days stay: {kept}")
    expect(sorted(path.name for path in dumps.glob("*.dump.gpg")) == ["e3-scheduled.dump.gpg"]
           and not (dumps / "e36-manual.part").exists(), "encrypted dumps and left-over parts leave by age too")
    expect((dumps / "files/2026-01-01.json").exists(), "signature copies are not erasable data and stay")
    expect(sorted(path.name for path in (store / "objects").iterdir()) == [shared, fresh],
           "an object leaves with the last manifest that names it")
    expect(not (store / "old.manifest").exists() and (store / "young.manifest").exists(), "manifests leave by age")
    # A volume with nothing in it, and a store without a manifest left.
    for path in [*dumps.glob("*.dump"), *dumps.glob("*.dump.gpg"), *store.glob("*.manifest*")]:
        path.unlink()
    result = subprocess.run(["sh", "-c", expiry], capture_output=True, text=True)
    expect(result.returncode == 0 and not list((store / "objects").iterdir()), f"empty volumes: {result.stderr}")
finally:
    shutil.rmtree(directory, ignore_errors=True)
valid_sh(deliver.expiry_script(35))
expect("tail -n +" not in storage.backup_script(OBJECTS, "a.manifest", None),
       "with expiry by age no manifest leaves by count")

# A scheduled run of an expiring service.
EXPIRING = CONFIG | {"expireAfterDays": 35}
now = datetime(2026, 12, 22, 12, 0, tzinfo=timezone.utc)
taken = int(now.timestamp()) - 3600
with patch.dict(backup.deliver.SERVICES, {"demo": EXPIRING}):
    sh = FakeShell(modified=str(taken))
    expect(backup.back_up("demo", 23, sh=sh, say=lambda _: None, now=lambda: now) is None, "no backup is due")
    expect(any(c[-1] == deliver.expiry_script(35) for c in sh.commands), "old backups expire all the same")
    url, body = sh.posts[0]
    resource = body["resourceMetrics"][0]
    point = resource["scopeMetrics"][0]["metrics"][0]
    expect(sh.authorities == ["the local authority"], f"only the local authority is trusted: {sh.authorities}")
    expect(url == "https://127.0.0.1:19090/api/v1/otlp/v1/metrics" and point["name"] == "kbi.backup.newest"
           and point["gauge"]["dataPoints"][0]["asInt"] == str(taken)
           and {a["key"]: a["value"]["stringValue"] for a in resource["resource"]["attributes"]}
           == {"service.name": "demo", "service.namespace": "kbi"}, f"the newest dump's time is sent: {url} {body}")
    only_authority = {"LOCAL_CA_CERT": SECRETS["LOCAL_CA_CERT"]}
    with patch.object(FakeShell, "keychain_get", lambda self, name: only_authority.get(name)):
        sh = FakeShell(modified=str(taken - 90000))
        refused(lambda: backup.back_up("demo", 23, sh=sh, say=lambda _: None, now=lambda: now), backup.BackupError,
                "a failed backup is reported")
        expect(sh.posts, "and its age still reaches Prometheus")
sh = FakeShell(modified=str(taken))
backup.back_up("demo", 23, sh=sh, say=lambda _: None, now=lambda: now)
expect(not sh.posts and len(sh.commands) == 1, "a service without an age limit sends nothing")

# The scheduled run drills when no drill passed for 30 days (PRD-003 NFR-008).
reports = Path(tempfile.mkdtemp(prefix="kbi-drills-"))


def drilled_report(result, days_ago):
    (reports / "demo.json").write_text(json.dumps(
        {"result": result, "checkedAt": datetime.fromtimestamp(now.timestamp() - days_ago * 86400,
                                                               timezone.utc).isoformat()}))


def drills(sh):
    return [c for c in sh.commands if any(str(a).endswith("restore-drill.py") for a in c)]


try:
    with patch.object(backup, "DRILL_REPORTS", reports):
        for result, days_ago, due in (("passed", 29, False), ("passed", 31, True), ("failed", 1, True)):
            drilled_report(result, days_ago)
            sh = FakeShell()
            backup.drill_if_due("demo", sh=sh, say=lambda _: None, now=lambda: now)
            expect(bool(drills(sh)) == due and (not due or drills(sh)[0][-1] == "demo"),
                   f"a drill that {result} {days_ago} days ago: {sh.commands}")
        drilled_report("passed", 29)
        sh = FakeShell()
        backup.drill_if_due("demo", sh=sh, say=lambda _: None, now=lambda: now)
        point = sh.posts[0][1]["resourceMetrics"][0]["scopeMetrics"][0]["metrics"][0]
        expect(point["name"] == "kbi.restore.drill.passed"
               and point["gauge"]["dataPoints"][0]["asInt"] == str(int(now.timestamp()) - 29 * 86400),
               f"the last passed drill's time is sent: {point}")
        (reports / "demo.json").unlink()
        sh = FakeShell(objects_status=0)
        backup.drill_if_due("demo", sh=sh, say=lambda _: None, now=lambda: now)
        expect(drills(sh) and not sh.posts, "without a report there is a drill and nothing to send")
finally:
    shutil.rmtree(reports, ignore_errors=True)

# The alerts, by promtool.
directory = Path(tempfile.mkdtemp(prefix="kbi-rules-"))
try:
    (directory / "backups.yaml").write_bytes(deliver.backup_rules(["demo"]))
    alert = {"exp_labels": {"severity": "critical", "service": "demo", "job": "kbi/demo"},
             "exp_annotations": {"summary": "demo has had no successful backup for 26 hours"}}
    drill_alert = {"exp_labels": {"severity": "critical", "service": "demo", "job": "kbi/demo"},
                   "exp_annotations": {"summary": "demo has had no passed restore drill for 40 days"}}
    cases = [
        # A drill that passed at the start: quiet after 39 days, firing after 41.
        {"interval": "1d", "input_series": [{"series": 'kbi_restore_drill_passed_seconds{job="kbi/demo"}',
                                             "values": "0x45"}],
         "alert_rule_test": [{"eval_time": "39d", "alertname": "RestoreDrillOverdue", "exp_alerts": []},
                             {"eval_time": "41d", "alertname": "RestoreDrillOverdue", "exp_alerts": [drill_alert]}]},
        # A backup an hour old at the start, and no newer one: quiet at 25 hours, firing at 27.
        {"interval": "1h", "input_series": [{"series": 'kbi_backup_newest_seconds{job="kbi/demo"}',
                                             "values": "0x30"}],
         "alert_rule_test": [{"eval_time": "25h", "alertname": "BackupMissing", "exp_alerts": []},
                             {"eval_time": "27h", "alertname": "BackupMissing", "exp_alerts": [alert]}]},
        {"interval": "1h", "input_series": [],
         "alert_rule_test": [{"eval_time": "1h", "alertname": "BackupMissing", "exp_alerts": [alert]}]},
    ]
    (directory / "tests.json").write_text(json.dumps(
        {"rule_files": ["backups.yaml"], "evaluation_interval": "1m", "tests": cases}))
    promtool = subprocess.run([sys.executable, str(REPO / "scripts/tools.py"), "path", "promtool"],
                              capture_output=True, text=True, check=True).stdout.strip()
    result = subprocess.run([promtool, "test", "rules", "tests.json"], cwd=directory, capture_output=True, text=True)
    expect(result.returncode == 0, f"the backup alert: {result.stdout}{result.stderr}")
finally:
    shutil.rmtree(directory, ignore_errors=True)

valid = storage.ENTRY.match(f"{KEY} {DIGEST}")
expect(valid, "the key layout of the service")

print("Backup checks passed: valid sh with credentials only in the environment and only well-formed names; the "
      "database is dumped before its objects are copied; the drill restores into an empty store without a network "
      "and fails on a missing or altered object; scheduled runs keep backups under 24 hours apart; expiring "
      "services lose every backup after 35 days and raise an alert after 26 hours without one; scheduled runs "
      "drill after 30 days without a passed drill, with an alert after 40.")
