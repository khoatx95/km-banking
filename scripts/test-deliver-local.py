#!/usr/bin/env python3
"""Self-test of local delivery (DEC-013 K24) and release versioning (DEC-013 K23 Q3).

- scripts/release_version.py: the bump of each commit type, the first release, tags per service,
  and commits counted only when they change the service (in a temporary Git repository).
- scripts/deliver-local.py with Docker, Cosign, the Keychain and HTTP replaced by a fake:
  build once and deploy by digest, check and sign before deploying, secrets never on a command
  line, rollback to the previous digest when the new one is unhealthy, keeping the data, no tag after a failure,
  a restore drill of the backup before deploying, and refusal with uncommitted changes, a failing image
  check or a backup that fails its drill.
"""
from contextlib import redirect_stdout
import atexit
import base64
import importlib.util
import io
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
from unittest.mock import patch

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
import release_version as rv  # noqa: E402

spec = importlib.util.spec_from_file_location("deliver_local", REPO / "scripts/deliver-local.py")
deliver = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deliver)


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


# The services this repository deploys; their database networks are checked against the Compose file.
DEPLOYED = dict(deliver.SERVICES)
# A fixture service: no real service needs to exist for the delivery steps to be tested.
DEMO = {
    "image": "DEMO_IMAGE",
    "secrets": {"DEMO_DB_PASSWORD": "password", "DEMO_DB_RUNTIME_PASSWORD": "password", "DEMO_BACKUP_KEY": "password",
                "DEMO_SIGNING_KEY": "rsa", "DEMO_TOKEN_KEY": "ec", "DEMO_DATA_KEY": "aes256"},
    "optional": ["DEMO_RETIRED_KEYS"],
    "settings": {"DEMO_ADMIN_USERNAME": "operator"},
    "public": {"DEMO_VERIFYING_KEY": "DEMO_SIGNING_KEY"},
    "sbom": "/app/META-INF/sbom/application.cdx.json",
    "health": "http://127.0.0.1:18080/actuator/health",
    "smoke": ["http://127.0.0.1:18080/actuator/health/readiness"],
    "database": {"container": "demo-db", "name": "demo", "owner": "demo", "ownerSecret": "DEMO_DB_PASSWORD",
                 "runtime": "demo_app", "runtimeSecret": "DEMO_DB_RUNTIME_PASSWORD", "backups": "demo-db-backups",
                 "network": "demo-data", "backupKeySecret": "DEMO_BACKUP_KEY"},
}
FIXTURE = Path(tempfile.mkdtemp(prefix="kbi delivery "))
atexit.register(shutil.rmtree, FIXTURE, True)
(FIXTURE / "deploy/local").mkdir(parents=True)
(FIXTURE / "deploy/local/prometheus.yml").write_bytes((REPO / "deploy/local/prometheus.yml").read_bytes())
(FIXTURE / "services/demo").mkdir(parents=True)
(FIXTURE / "services/demo/slo-rules.yaml").write_text("groups: []\n")
(FIXTURE / "services/demo/alert-rules.yaml").write_text("groups: [] # own alerts\n")


# Release versions.
for subject, body, part in (("feat(demo): add sessions", "", "minor"), ("fix: off by one", "", "patch"),
                            ("perf: cache keys", "", "patch"), ("feat!: drop v1", "", "major"),
                            ("refactor(demo): move", "BREAKING CHANGE: new table", "major"),
                            ("docs: typo", "", None), ("test: more", "", None), ("Add stuff", "", None)):
    expect(rv.bump(subject, body) == part, f"bump({subject!r}) should be {part}")
expect(rv.next_version(None, "0.1.0", [("docs: x", "")]) == "0.1.0", "first release takes the pom version")
expect(rv.next_version(None, "0.1.0", []) is None, "no commits, no release")
expect(rv.next_version("1.2.3", "0.1.0", [("fix: a", ""), ("feat: b", "")]) == "1.3.0", "highest bump wins")
expect(rv.next_version("1.2.3", "0.1.0", [("fix: a", ""), ("feat!: b", "")]) == "2.0.0", "breaking is major")
expect(rv.next_version("1.2.3", "0.1.0", [("docs: a", ""), ("chore: b", "")]) is None, "nothing releasable")

with tempfile.TemporaryDirectory(prefix="kbi release ") as temporary:
    repo = Path(temporary)
    git = ["git", "-c", "user.name=test", "-c", "user.email=test@example.invalid", "-c", "commit.gpgsign=false",
           "-c", "tag.gpgsign=false", "-C", str(repo)]

    def commit(path, subject):
        (repo / path).parent.mkdir(parents=True, exist_ok=True)
        (repo / path).write_text(subject)
        subprocess.run([*git, "add", "-A"], check=True)
        subprocess.run([*git, "commit", "-q", "-m", subject], check=True)

    subprocess.run([*git, "init", "-q"], check=True)
    commit("services/demo/pom.xml", "feat(demo): start")
    (repo / "services/demo/pom.xml").write_text(
        '<project xmlns="http://maven.apache.org/POM/4.0.0"><version>0.1.0-SNAPSHOT</version></project>')
    subprocess.run([*git, "commit", "-q", "-am", "build: version"], check=True)
    expect(rv.pom_version("demo", repo=repo) == "0.1.0", "pom version without -SNAPSHOT")
    expect(rv.last_release("demo", repo=repo) == (None, None), "no release yet")
    subprocess.run([*git, "tag", "demo-v0.1.0"], check=True)
    subprocess.run([*git, "tag", "orders-v9.0.0"], check=True)
    commit("services/orders/A.java", "feat(orders): unrelated")
    commit("services/demo/B.java", "fix(demo): bug")
    tag, version = rv.last_release("demo", repo=repo)
    commits = rv.commits_since("demo", tag, repo=repo)
    expect((tag, version) == ("demo-v0.1.0", "0.1.0") and commits == [("fix(demo): bug", "")],
           f"only the service's commits since its tag: {tag} {commits}")
    expect(rv.next_version(version, "0.1.0", commits) == "0.1.1", "fix after 0.1.0 is 0.1.1")


# Delivery, with every external effect faked.
DIGEST = "localhost:5005/kbi/demo@sha256:" + "a" * 64
OLD = "localhost:5005/kbi/demo@sha256:" + "b" * 64


class FakeShell:
    def __init__(self, dirty=False, check_status=0, healthy=True, deploy_fails=False, state=None, e2e_status=0,
                 drill_status=0, schema=True):
        self.commands, self.envs, self.inputs, self.keychain = [], [], [], {}
        self.states = {"demo": dict(state or {})}
        self.dirty, self.check_status, self.is_healthy, self.deploy_fails = dirty, check_status, healthy, deploy_fails
        self.saved, self.e2e_status, self.drill_status = None, e2e_status, drill_status
        self.schema = schema

    def run(self, command, env=None, input=None, check=True):
        self.commands.append(list(command))
        self.envs.append(dict(env or {}))
        self.inputs.append(input or "")
        out, code = "", 0
        joined = " ".join(map(str, command))
        if command[:2] == ["git", "status"]:
            out = " M services/demo/pom.xml" if self.dirty else ""
        elif command[:2] == ["git", "rev-parse"]:
            out = "c" * 40
        elif input and "from pg_tables" in input:
            out = "t" if self.schema else "f"
        elif command[:2] == ["docker", "inspect"]:
            out = json.dumps([DIGEST])
        elif "check-image.py" in joined:
            code = self.check_status
        elif "test-deployed.py" in joined:
            code = self.e2e_status
        elif "restore-drill.py" in joined:
            code = self.drill_status
            out = f"Restore drill of demo: {'failed' if code else 'passed'} (1 attempt(s))\n  recovery time 0.4 s\n"
        elif command[:2] == ["docker", "run"] and "stat" in command:
            out = "997\n"
        elif command[:2] == ["docker", "create"]:
            out = "container1"
        elif command[:2] == ["docker", "cp"]:
            Path(command[3]).write_text('{"bomFormat": "CycloneDX"}')
        elif "generate-key-pair" in command:
            prefix = Path(command[command.index("--output-key-prefix") + 1])
            prefix.with_suffix(".key").write_text("PRIVATE")
            prefix.with_suffix(".pub").write_text("PUBLIC")
        elif command[0] == "openssl":
            out = "-----BEGIN PRIVATE KEY-----\nAAAA\nBBBB\n-----END PRIVATE KEY-----\n"
        elif command[:2] == ["docker", "compose"] and "demo" in command and "up" in command:
            if self.deploy_fails and (env or {}).get("DEMO_IMAGE") == DIGEST:
                code = 1
        if check and code:
            raise deliver.DeliveryError(f"{joined} failed")
        return subprocess.CompletedProcess(command, code, out, "")

    def get(self, url):
        if not self.is_healthy and self.envs and self.envs[-1].get("DEMO_IMAGE") == DIGEST:
            return 503, ""
        return 200, '{"status":"UP"}' if "health" in url else "{}"

    def tool(self, name):
        return name

    def keychain_get(self, name):
        return self.keychain.get(name)

    def keychain_set(self, name, value):
        self.keychain[name] = value

    def state(self, service):
        return self.states.get(service, {})

    def save_state(self, service, state):
        self.saved = state

    def ran(self, *parts):
        return [c for c in self.commands if all(p in c for p in parts)]


def run_delivery(sh, version="0.1.0", config=DEMO):
    output = io.StringIO()
    with patch.object(rv, "last_release", return_value=(None, None)), \
            patch.object(rv, "commits_since", return_value=[("feat(demo): x", "")]), \
            patch.object(rv, "pom_version", return_value="0.1.0"), \
            patch.object(rv, "next_version", return_value=version), \
            patch.dict(deliver.SERVICES, {"demo": config}, clear=True), \
            patch.object(deliver, "REPO", FIXTURE), redirect_stdout(output):
        try:
            return deliver.deliver("demo", sh=sh, say=print), output.getvalue()
        except deliver.DeliveryError as error:
            return error, output.getvalue()


# A service with a command line releases it as a jar beside the deployment.
with_cli = FakeShell()
result, text = run_delivery(with_cli, config=DEMO | {"cli": "/app/demo-cli.jar"})
released = FIXTURE / "deploy/local/.state/releases/demo-cli-0.1.0.jar"
expect(result == 0 and released.is_file() and str(released) in text,
       f"the command line is copied out of the released image: {result}\n{text}")


# A successful first delivery.
sh = FakeShell()
result, text = run_delivery(sh)
expect(result == 0, f"delivery succeeds: {result}\n{text}")
expect(len(sh.ran("docker", "build")) == 1, "the image is built once")
deploys = [i for i, c in enumerate(sh.commands) if c[:2] == ["docker", "compose"] and "demo" in c and "up" in c]
expect(len(deploys) == 1 and sh.envs[deploys[0]]["DEMO_IMAGE"] == DIGEST, "deployed by digest, not by tag")
first_deploy = deploys[0]
for step in (("check-image.py",), ("test-deployed.py", DIGEST), ("sign",), ("attest", "cyclonedx"), ("attest", "slsaprovenance1"), ("verify",),
             ("verify-attestation", "cyclonedx"), ("verify-attestation", "slsaprovenance1")):
    positions = [i for i, c in enumerate(sh.commands) if all(any(p in str(a) for a in c) for p in step)]
    expect(positions and max(positions) < first_deploy, f"{step} runs before the deployment")
tags = sh.ran("git", "tag", "demo-v0.1.0")
expect(tags and "-a" in tags[0] and "### Features" in tags[0][tags[0].index("-m") + 1],
       "the release is tagged after a successful deployment, with notes in an annotated tag")
expect(sh.saved and sh.saved["current"] == DIGEST and sh.saved["previous"] is None, f"state recorded: {sh.saved}")
secrets = [v for k, v in sh.keychain.items() if k not in ("COSIGN_PUBLIC_KEY",)]
expect(len(sh.keychain) == 9 and all(v for v in secrets), f"secrets and signing key in the Keychain: {list(sh.keychain)}")
# A public key is derived over stdin from the private key in the Keychain.
compose_envs = [env for c, env in zip(sh.commands, sh.envs) if c[:2] == ["docker", "compose"] and "up" in c]
expect(compose_envs and all(env.get("DEMO_VERIFYING_KEY") for env in compose_envs),
       "a public key is derived from a private key in the Keychain")
expect(compose_envs and all(env.get("DEMO_ADMIN_USERNAME") == "operator" and env.get("DEMO_RETIRED_KEYS") == ""
                            for env in compose_envs), "settings are passed and missing optional values are empty")
pubout = [i for i, c in enumerate(sh.commands) if c[:3] == ["openssl", "pkey", "-pubout"]]
expect(pubout and "PRIVATE KEY" in sh.inputs[pubout[0]], "the private key reaches openssl on stdin only")
expect(not any(s in str(a) for c in sh.commands for a in c for s in secrets),
       "no secret appears on a command line")
expect(sh.keychain["DEMO_SIGNING_KEY"] == "AAAABBBB", "the RSA key is stored as its Base64 body")
expect(sh.keychain["DEMO_TOKEN_KEY"] == "AAAABBBB", "the elliptic curve key is stored as its Base64 body")
expect(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256"] in sh.commands,
       "an elliptic curve key is a P-256 key")
expect(all(c[1] != "push" or c[-1].startswith("localhost:5005/") for c in sh.commands if c[0] == "docker"),
       "pushes go to the local registry only")

# The database: runtime role on stdin, a backup before deploying, and the backup image of the Compose file.
provision = [i for i, (c, text) in enumerate(zip(sh.commands, sh.inputs)) if "psql" in c and "create role demo_app" in text]
backups = [i for i, c in enumerate(sh.commands) if c[:2] == ["docker", "run"] and any("pg_dump" in a for a in c)]
expect(provision and backups and max(provision + backups) < first_deploy, "role and backup come before the deployment")
expect(sh.keychain["DEMO_DB_RUNTIME_PASSWORD"] in sh.inputs[provision[0]], "the runtime password travels on stdin")
expect(sh.envs[backups[0]].get("PGPASSWORD") == sh.keychain["DEMO_DB_PASSWORD"] and "-e" in sh.commands[backups[0]]
       and "PGPASSWORD" in sh.commands[backups[0]], "pg_dump gets the owner password from the environment")
expect(any(f"kbi-local_demo-db-backups:/backups" == a for a in sh.commands[backups[0]]), "backups go to the named volume")
expect(sh.commands[backups[0]][sh.commands[backups[0]].index("--network") + 1] == "kbi-local_demo-data",
       "the backup runs on the database's own network (DEC-013 K9)")
expect(not any("pg_restore" in str(c) for c in sh.commands), "a successful delivery restores nothing")
# The restore drill (STD-DB-09, STD-REL-09) restores the backup just taken, before the deployment.
drills = [i for i, c in enumerate(sh.commands) if "restore-drill.py" in " ".join(map(str, c))]
saved_backup = re.search(r"\S+\.dump\.gpg", sh.commands[backups[0]][-1]).group(0)
expect(sh.envs[backups[0]].get("BACKUP_KEY") == sh.keychain["DEMO_BACKUP_KEY"], "the dump is encrypted with its key")
expect(drills and backups[0] < drills[0] < first_deploy and sh.commands[drills[0]][-3:] == ["demo", "--backup", saved_backup],
       f"the drill restores the backup just taken, before the deployment: {sh.commands[drills[0]] if drills else None}")
expect(sh.envs[drills[0]] == {name: sh.keychain[name]
                              for name in ("DEMO_DB_PASSWORD", "DEMO_DB_RUNTIME_PASSWORD", "DEMO_BACKUP_KEY")},
       "the drill gets the database passwords and the backup key, and only them, from the environment")
expect("Restore drill of demo: passed" in text, "the drill's result is reported")
jaeger = [i for i, c in enumerate(sh.commands) if c[:2] == ["docker", "compose"] and c[-1] == "jaeger" and "up" in c]
expect(jaeger and jaeger[0] < first_deploy, "the trace store runs before the service that sends to it")
# The first release finds a database without a schema: there is nothing to restore yet.
def drilled(sh):
    return any("restore-drill.py" in " ".join(map(str, command)) for command in sh.commands)


first = FakeShell(schema=False, drill_status=1)
result, text = run_delivery(first)
expect(result == 0 and not drilled(first) and "no restore drill" in text,
       f"a first delivery has nothing to drill: {result} {text}")
# After a release, an empty database is a loss, so the drill runs and stops the delivery.
emptied = FakeShell(schema=False, drill_status=1, state={"current": OLD})
result, text = run_delivery(emptied)
expect(isinstance(result, deliver.DeliveryError) and drilled(emptied),
       f"a database emptied after a release fails its drill: {result}")
compose_text = (REPO / "deploy/local/compose.yaml").read_text()
databases = re.findall(r"^\s+image: (postgres:\S+)$", compose_text, re.M)
expect(all(image == deliver.DATABASE_IMAGE for image in databases),
       f"the backup image is the database image of the Compose file: {databases}")
# Prometheus (DEC-013 K38 Q2, Q3): its files reach its volume on stdin before the deployment, then it restarts.
expect(f"image: {deliver.PROMETHEUS_IMAGE}" in compose_text, "the copy uses Prometheus's image of the Compose file")
copies = [i for i, c in enumerate(sh.commands) if c[:2] == ["docker", "run"] and "kbi-local_prometheus-config:/etc/prometheus" in c]
expect(copies and copies[0] < first_deploy, "Prometheus's configuration is copied before the deployment")
expect(copies and not any("/" in a and Path(a).is_absolute() and Path(a).exists() for a in sh.commands[copies[0]]),
       "nothing from the host is mounted for Prometheus")
archive = tarfile.open(fileobj=io.BytesIO(base64.b64decode(sh.inputs[copies[0]])))
expect(sorted(archive.getnames()) == ["prometheus.yml", "rules/demo-alerts.yaml", "rules/demo.yaml"],
       "Prometheus gets its configuration, every service's SLO rules and its own alerts")
expect(archive.extractfile("rules/demo-alerts.yaml").read() == b"groups: [] # own alerts\n",
       "a service's own alerts are copied as they are")
expect(archive.extractfile("rules/demo.yaml").read() == (FIXTURE / "services/demo/slo-rules.yaml").read_bytes(),
       "the rules are the generated slo-rules.yaml")
expect(any(c[-1] == "prometheus" and "--force-recreate" in c for c in sh.commands[copies[0]:]),
       "Prometheus restarts with the new files")
for service, config in DEPLOYED.items():
    if "database" not in config:
        continue
    expect(f"  {config['database']['network']}:\n    internal: true" in compose_text,
           f"{service}'s database network is declared internal in the Compose file")

# A service whose backups expire (PRD-003 FR-025): no dump leaves by count alone, the age limit runs
# after the backup, the restore drill gets the new image to check the restored log with, Prometheus gets
# an alert for a missing backup, and delivery schedules the daily backup.
EXPIRING = DEMO | {"expireAfterDays": 35,
                   "restoreCheck": {"main": "com.kbi.demo.Check", "urlVariable": "DEMO_DB_URL", "url": "{database}"}}
expiring = FakeShell()
result, text = run_delivery(expiring, config=EXPIRING)
expect(result == 0, f"{result}\n{text}")
dumps = [i for i, c in enumerate(expiring.commands) if any("pg_dump" in str(a) for a in c)]
expect(dumps and "xargs" not in expiring.commands[dumps[0]][-1], "the dump removes no older one by count")
expiry = [i for i, c in enumerate(expiring.commands) if c[:2] == ["docker", "run"] and c[-1] == deliver.expiry_script(35)]
expect(expiry and dumps[0] < expiry[0] and "kbi-local_demo-db-backups:/backups" in expiring.commands[expiry[0]]
       and expiring.commands[expiry[0]][expiring.commands[expiry[0]].index("--network") + 1] == "none",
       "the age limit applies to the backups volume, without a network")
drill = expiring.ran("--backup")[0]
expect(drill[-2:] == ["--image", DIGEST], f"the drill checks with the new release: {drill}")
scheduled = [i for i, c in enumerate(expiring.commands) if c[-2:] == ["demo", "--schedule"]]
tagged = [i for i, c in enumerate(expiring.commands) if c[:2] == ["git", "tag"]]
expect(scheduled and tagged[0] < scheduled[0], "the daily backup is scheduled after the release")
copy = [i for i, c in enumerate(expiring.commands) if "kbi-local_prometheus-config:/etc/prometheus" in c][0]
files = tarfile.open(fileobj=io.BytesIO(base64.b64decode(expiring.inputs[copy])))
rules = files.extractfile("rules/backups.yaml").read().decode()
expect('kbi_backup_newest_seconds{job="kbi/demo"}' in rules and str(26 * 3600) in rules,
       f"Prometheus alerts after 26 hours without a backup:\n{rules}")
expect(not sh.ran("--schedule") and not any("--image" in c for c in sh.ran("--backup")),
       "a service without an age limit or a log check is delivered as before")


class Unschedulable(FakeShell):
    def run(self, command, env=None, input=None, check=True):
        result = super().run(command, env, input, check)
        if command[-1] == "--schedule":
            return subprocess.CompletedProcess(command, 1, "", "ERROR: launchctl refused")
        return result


refusing = Unschedulable()
result, text = run_delivery(refusing, config=EXPIRING)
expect(isinstance(result, deliver.DeliveryError) and "not scheduled" in str(result) and refusing.saved,
       f"an unscheduled backup fails the delivery after the release is recorded: {result}")

# A service without a database that mounts the engine's socket (the sandbox runner).
WORKER = {key: value for key, value in DEMO.items() if key != "database"} | {"socket": True}
worker = FakeShell(state={"current": OLD})
result, text = run_delivery(worker, config=WORKER)
expect(result == 0 and not worker.ran("restore-drill.py") and not any("pg_dump" in str(c) for c in worker.commands),
       f"nothing to back up without a database\n{text}")
expect(all(env.get("DOCKER_SOCKET_GID") == "997"
           for c, env in zip(worker.commands, worker.envs) if c[:2] == ["docker", "compose"] and "up" in c),
       "the service joins the group of the engine's socket")
stopped = FakeShell(state={"current": OLD}, healthy=False)
result, text = run_delivery(stopped, config=WORKER)
expect(isinstance(result, deliver.DeliveryError) and f"roll back to {OLD}\n" in text,
       f"a rollback without a backup names none\n{text}")

# A service without a database whose health port is not published (the gateway): its smoke test
# expects the status of a refusal, and `compose --wait` waits for its health check.
EDGE = {key: value for key, value in DEMO.items() if key not in ("database", "health")} | {
    "smoke": [{"url": "https://127.0.0.1:18300/", "status": 404}]}


class Refusing(FakeShell):
    def get(self, url):
        status, body = super().get(url)
        return (404, "") if status == 200 and url.endswith(":18300/") else (status, body)


result, text = run_delivery(Refusing(), config=EDGE)
expect(result == 0, f"the expected refusal passes the smoke test\n{text}")
result, text = run_delivery(FakeShell(), config=EDGE)
expect(isinstance(result, deliver.DeliveryError) and "answered 200, not 404" in text,
       f"another status fails it\n{text}")

import platform_local  # noqa: E402
with patch.object(platform_local, "authority", lambda env: ("key", "certificate")), \
        patch.object(platform_local, "issue", lambda *args: ("server key", "server certificate")):
    expect(set(platform_local.server_volume({}, "demo")) == {"demo-certs"}
           and set(platform_local.service_volumes({}, "demo")) == {"demo-certs", "demo-db-certs"},
           "only a service with a database gets certificates of one")

# A second delivery reuses the Keychain entries.
again = FakeShell(state={"current": OLD})
again.keychain = dict(sh.keychain)
result, text = run_delivery(again, "0.2.0")
expect(result == 0 and "created" not in text and not again.ran("generate-key-pair"), "existing secrets are reused")
expect(again.saved["previous"] == OLD, "the previous digest is kept for rollback")

# An unhealthy version rolls back to the previous digest and is not tagged.
for case in ({"healthy": False}, {"deploy_fails": True}):
    failing = FakeShell(state={"current": OLD}, **case)
    result, text = run_delivery(failing)
    rollbacks = [env for c, env in zip(failing.commands, failing.envs)
                 if c[:2] == ["docker", "compose"] and "up" in c and env.get("DEMO_IMAGE") == OLD]
    expect(isinstance(result, deliver.DeliveryError) and rollbacks, f"{case}: rolled back to the previous digest\n{text}")
    expect(not failing.ran("git", "tag") and failing.saved is None, f"{case}: no tag and no new state")

# The release deployed now runs against the schema the new digest migrated, before anything is
# deployed (DEC-013 K32 Q2); the first delivery has no previous release.
second = FakeShell(state={"current": OLD})
run_delivery(second)
tests = next(c for c in second.commands if "test-deployed.py" in " ".join(map(str, c)))
expect(tests[-2:] == ["--previous", OLD], "the previous release runs against the new schema")
first = FakeShell()
run_delivery(first)
expect("--previous" not in next(c for c in first.commands if "test-deployed.py" in " ".join(map(str, c))),
       "no previous release on the first delivery")
incompatible = FakeShell(state={"current": OLD}, e2e_status=1)
result, text = run_delivery(incompatible)
expect(isinstance(result, deliver.DeliveryError) and "previous release" in str(result)
       and not any(c[:2] == ["docker", "compose"] and "up" in c and c[-1] == "demo" for c in incompatible.commands),
       f"an incompatible schema stops the delivery before deploying\n{text}")

# A rollback keeps the data: no restore, the backup stays (DEC-013 K32 Q3).
failed = FakeShell(state={"current": OLD}, healthy=False)
result, text = run_delivery(failed)
expect(isinstance(result, deliver.DeliveryError) and not any("pg_restore" in str(c) for c in failed.commands),
       f"no restore on rollback\n{text}")
expect("keeping the data" in text and "before-0.1.0.dump.gpg stays available" in text, "the backup is named for a manual restore")

# Without a previous version, a failed deployment stops the service.
failing = FakeShell(healthy=False)
result, text = run_delivery(failing)
expect(isinstance(result, deliver.DeliveryError) and failing.ran("docker", "compose", "stop", "demo"),
       f"no previous version: the service is stopped\n{text}")

# Refusals before anything is built or deployed.
dirty = FakeShell(dirty=True)
result, _ = run_delivery(dirty)
expect(isinstance(result, deliver.DeliveryError) and not dirty.ran("docker"), "uncommitted changes are refused")
bad = FakeShell(check_status=1)
result, _ = run_delivery(bad)
expect(isinstance(result, deliver.DeliveryError) and not bad.ran("cosign", "sign")
       and not bad.ran("docker", "compose", "demo"), "a failing image check stops before signing and deploying")
broken = FakeShell(e2e_status=1, state={"current": OLD})
result, _ = run_delivery(broken)
expect(isinstance(result, deliver.DeliveryError) and not broken.ran("docker", "compose", "demo")
       and not broken.ran("pg_dump") and not broken.ran("git", "tag"),
       "failing end-to-end tests stop before the backup and the deployment")
unrestorable = FakeShell(drill_status=1, state={"current": OLD})
result, text = run_delivery(unrestorable)
expect(isinstance(result, deliver.DeliveryError) and "restore drill" in str(result)
       and not any(c[:2] == ["docker", "compose"] and "up" in c and c[-1] == "demo" for c in unrestorable.commands)
       and not unrestorable.ran("git", "tag"), f"a backup that fails its restore drill stops the deployment\n{text}")
# Warning mode (DEC-012): failed checks are reported as warnings, and delivery goes on.
warned = FakeShell(check_status=1, e2e_status=1, drill_status=1, state={"current": OLD})
with patch.object(deliver, "verification_mode", return_value="warn"):
    result, text = run_delivery(warned)
expect(result == 0 and warned.ran("cosign", "sign") and warned.ran("docker", "compose", "demo")
       and text.count("WARNING") == 3, f"warning mode delivers despite failed checks\n{text}")
expect(not (FIXTURE / "verification").exists(), "warning mode writes no history")
quiet = FakeShell()
result, text = run_delivery(quiet, version=None)
expect(result == 0 and not quiet.ran("docker", "build") and "nothing to release" in text, "nothing to release")

# Release notes and version consistency (DEC-013 K27 Q1).
import changelog  # noqa: E402
text = changelog.notes([("feat(demo)!: drop v1", ""), ("feat: sessions", ""), ("fix(demo): off by one", ""),
                        ("perf: cache", ""), ("docs: typo", ""), ("refactor: move", "BREAKING CHANGE: table")])
expect(text.index("### Breaking changes") < text.index("### Features") < text.index("### Fixes")
       and "- **demo:** drop v1" in text and "- move" in text and "typo" not in text and "- cache" in text,
       f"notes are grouped by kind:\n{text}")
expect(changelog.notes([("docs: only", ""), ("ci: only", "")]) == "", "no releasable commits, no notes")
with tempfile.TemporaryDirectory(prefix="kbi changelog ") as temporary:
    repo = Path(temporary)
    git = ["git", "-c", "user.name=test", "-c", "user.email=test@example.invalid", "-c", "commit.gpgsign=false",
           "-c", "tag.gpgsign=false", "-C", str(repo)]
    subprocess.run([*git, "init", "-q"], check=True)
    for path, subject, tag in (("services/demo/a", "feat(demo): start", "demo-v0.1.0"), ("services/demo/b", "fix(demo): bug", "demo-v0.1.1"),
                               ("services/demo/c", "feat(demo): more", "demo-v0.3.0")):
        (repo / path).parent.mkdir(parents=True, exist_ok=True)
        (repo / path).write_text(subject)
        subprocess.run([*git, "add", "-A"], check=True)
        subprocess.run([*git, "commit", "-q", "-m", subject], check=True)
        subprocess.run([*git, "tag", tag], check=True)
    problems = changelog.inconsistent("demo", repo=repo)
    expect(problems == ["demo-v0.3.0: the commits since demo-v0.1.1 give 0.2.0"], f"version consistency: {problems}")
    log = changelog.changelog("demo", repo=repo)
    expect(log.index("## 0.3.0") < log.index("## 0.1.1") < log.index("## 0.1.0") and "- **demo:** bug" in log,
           f"changelog newest first:\n{log}")

# Gates of scripts/test-deployed.py (DEC-013 K25 Q2).
spec = importlib.util.spec_from_file_location("test_deployed", REPO / "scripts/test-deployed.py")
deployed = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deployed)


def zap_report(*alerts):
    return {"site": [{"alerts": [{"pluginid": pid, "name": name, "riskcode": risk, "instances": [{"uri": uri}]}
                                 for pid, name, risk, uri in alerts]}]}


quiet_out = []
expect(deployed.zap_gate(zap_report(("10038", "CSP", "2", "http://demo:8080/")), [], out=quiet_out.append) == [],
       "Medium ZAP alerts are reported only")
blocking = deployed.zap_gate(zap_report(("40018", "SQL Injection", "3", "http://demo:8080/api/v1/users")), [],
                             out=quiet_out.append)
expect(len(blocking) == 1 and "SQL Injection" in blocking[0], "High ZAP alerts fail")
with tempfile.TemporaryDirectory(prefix="kbi zap ") as temporary:
    root = Path(temporary)
    entry = {"pluginId": "40018", "uri": "http://demo:8080/api/v1/users", "decision": "knowledge/decisions/DEC-999-zap.md",
             "expires": "2999-01-01"}
    (root / "knowledge/decisions").mkdir(parents=True)
    (root / entry["decision"]).write_text("# DEC-999\n\n- Status: decided\n\n```zap-exception\n"
                                          + json.dumps(entry) + "\n```\n")
    expect(deployed.zap_gate(zap_report(("40018", "SQL Injection", "3", entry["uri"])), [entry], repo=root,
                             out=quiet_out.append) == [], "a decided exception accepts a High alert")
    (root / entry["decision"]).write_text((root / entry["decision"]).read_text().replace("decided", "pending"))
    try:
        deployed.zap_gate(zap_report(("40018", "SQL Injection", "3", entry["uri"])), [entry], repo=root,
                          out=quiet_out.append)
        raise AssertionError("an exception of a pending record must be rejected")
    except ValueError:
        pass

# Only a test stack publishes what the local stack keeps inside, and only to this computer.
with patch.dict(deployed.deliver.SERVICES, {"inside": {"test": {"port": "7", "publish": True}},
                                            "open": {"test": {"port": "8"}}}):
    expect(json.loads(deployed.published_ports(["inside", "open"]))
           == {"services": {"inside": {"ports": ["127.0.0.1:7:8080"]}}},
           "a test stack publishes the ports of the services that ask, on 127.0.0.1")
    expect(deployed.published_ports(["open"]) == "", "no file where nothing is published")

# A service without an API of its own is tested in the stack of the service that uses it.
with patch.dict(deployed.deliver.SERVICES, {"worker": {"test": {"port": "1", "testedBy": "demo"}}}):
    test_service, redirected = deployed.test_service, []
    with patch.object(deployed, "test_service", lambda *args, **kwargs: redirected.append((args, kwargs)) or 0), \
            redirect_stdout(io.StringIO()):
        test_service("worker", "worker:1", True, False, previous="worker:0")
expect(redirected == [(("demo", None, False, False), {"given": {"worker": "worker:1"}})],
       f"the tester's stack runs the given image, without fuzzing or a previous release: {redirected}")

# What only the running stack shows is asked of the database until it holds.
checks = {"test": {"checks": [{"name": "the worker asked", "sql": "select true"}]}, "database": DEMO["database"]}
with patch.dict(deployed.deliver.SERVICES, {"demo": checks}), redirect_stdout(io.StringIO()):
    answers = iter(["f", "t"])
    with patch.object(deployed.deliver, "psql", lambda *args, **kwargs: next(answers)):
        expect(deployed.stack_checks("demo", "p", {}, None, wait=lambda seconds: None) == [], "a later yes passes")
    with patch.object(deployed.deliver, "psql", lambda *args, **kwargs: "f"):
        expect(deployed.stack_checks("demo", "p", {}, None, wait=lambda seconds: None, attempts=2)
               == ["the worker asked"], "a check that never holds fails")

# A repair by hand reaches a service from a container of its network, not through a published port.
request_spec = importlib.util.spec_from_file_location("service_request", REPO / "scripts/service-request.py")
service_request = importlib.util.module_from_spec(request_spec)
request_spec.loader.exec_module(service_request)


def requested(answer, *arguments, token=""):
    calls = []

    def run(command, **options):
        calls.append((command, options["input"]))
        return subprocess.CompletedProcess(command, 0, answer, "")

    with redirect_stdout(io.StringIO()):
        status = service_request.main(list(arguments), run=run, environment={"KBI_TOKEN": token})
    return status, calls[0]


status, (command, sent) = requested("\nHTTP 202\n", "audit", "/v1/dead-letter-replays", "--method", "POST",
                                    token="secret-token")
expect(status == 0 and "kbi-local_services" in command and "https://audit:8080/v1/dead-letter-replays" in command
       and "/certs/ca.pem" in command, f"the request joins the network and checks the certificate: {command}")
expect("secret-token" not in " ".join(command) and sent == "Authorization: Bearer secret-token\n",
       "the token is passed on standard input only")
expect("@sha256:" in service_request.IMAGE, "the image of the request is pinned by digest")
status, (command, sent) = requested("\nHTTP 403\n", "audit", "/v1/audit-entries")
expect(status == 1 and sent == "", "a refusal fails the command")
expect(set(service_request.SERVICES) == set(deliver.SERVICES) - {"gateway"}, "every service behind the gateway")

# The load test judges what it measured against the targets of PRD-004 (scripts/test-load.py).
load_spec = importlib.util.spec_from_file_location("test_load", REPO / "scripts/test-load.py")
load_test = importlib.util.module_from_spec(load_spec)
load_spec.loader.exec_module(load_test)
expect(load_test.percentile(range(1, 101), 0.95) == 95 and load_test.percentile([], 0.5) is None,
       "a percentile is the value of the nearest rank")
# The test value of RFC 6238, appendix B, in its last six digits.
expect(load_test.totp("12345678901234567890", 59) == "287082", "the code of a second factor")
expect(load_test.client_addresses("172.20.0.0/16", 2) == ["172.20.255.254", "172.20.255.253"],
       "the load generator's addresses come from the end of the network")


def resource(service, trace, milliseconds, kind=2):
    return {"resource": {"attributes": [{"key": "service.name", "value": {"stringValue": service}}]},
            "scopeSpans": [{"spans": [{"traceId": trace, "kind": kind, "startTimeUnixNano": "1000000",
                                       "endTimeUnixNano": str(1000000 + milliseconds * 1000000)}]}]}


# Two documents in a row, as a streamed answer is; a client span does not count.
answer = (json.dumps({"result": {"resourceSpans": [resource("gateway", "a", 30), resource("bff", "a", 20),
                                                    resource("bff", "a", 15, kind=3)]}}) + "\n"
          + json.dumps({"result": {"resourceSpans": [resource("onboarding", "a", 10),
                                                     resource("gateway", "b", 9)]}}) + "\n")
traces = load_test.server_times(answer)
expect(traces["a"] == {"gateway": [30.0], "bff": [20.0], "onboarding": [10.0]} and traces["b"] == {"gateway": [9.0]},
       f"the server spans of each trace: {traces}")
expect(load_test.added_time(traces["a"]) == 20 and load_test.added_time(traces["b"]) is None,
       "gateway and bff add what the request at onboarding did not take")
measured = {"stepsAtRate": {"p95": 400}, "requests": {"sent": 3000, "seconds": 60}, "serverErrors": 1,
            "total": 1000, "opened": 10, "journeys": 10}
good = load_test.judge(measured, 50, [20.0] * 100, {"case queue": ([100.0] * 60, 0)})
expect(all(met for *_, met in good), f"every target met: {good}")
slow = load_test.judge({**measured, "stepsAtRate": {"p95": 501}, "serverErrors": 6, "opened": 9,
                        "requests": {"sent": 2000, "seconds": 60}},
                       50, [], {"case queue": ([2100.0] * 60, 0), "waiting legal holds": ([], 60)}, ["gateway"])
expect(not any(met for *_, met in slow), f"a missed or missing measure is a target that is not met: {slow}")
recovering = {**measured, "recoveries": {"asked": 50, "completed": 25, "waiting": 25, "checked": 50, "within60": 45},
              "recoverySteps": {"p95": 300}, "recoveryRequests": 1000, "recoveryServerErrors": 5}
expect(all(met for *_, met in load_test.judge(recovering, 50, [20.0] * 100, {})),
       "the targets of a recovery are met")
late = {**recovering, "recoveries": {"asked": 50, "completed": 24, "waiting": 25, "checked": 50, "within60": 44},
        "recoverySteps": {"p95": None}, "recoveryServerErrors": 6}
expect(sum(not met for *_, met in load_test.judge(late, 50, [20.0] * 100, {})) == 4,
       "each missed target of a recovery is reported")
expect(load_test.restarted_since({"gateway": 1, "bff": 0}, {"gateway": 2, "bff": 0, "jaeger": 0}) == ["gateway"],
       "a container that Docker restarted during the load")

# The penetration test counts a defence as held only when it saw it hold (scripts/test-penetration.py).
attack_spec = importlib.util.spec_from_file_location("test_penetration", REPO / "scripts/test-penetration.py")
attack_test = importlib.util.module_from_spec(attack_spec)
attack_spec.loader.exec_module(attack_test)


def attacks_read(*lines):
    results = attack_test.Results(out=lambda *_, **__: None)
    attack_test.read_attacks(lines, results)
    return results


held = 'ATTACK {"area": "access", "name": "a", "got": [404], "why": ""}'
broken = 'ATTACK {"area": "access", "name": "b", "got": [200], "why": "got 200"}'
ended = 'ATTACK-RESULT {"held": 1, "broken": 0}'
expect(not attacks_read(held, ended).broken(), "an attack that was refused is a defence that held")
expect([entry["name"] for entry in attacks_read(held, broken, ended).broken()] == ["b"], "an attack that got through")
expect(len(attacks_read(held).broken()) == 1, "attacks that stopped before their end have not shown anything")
expect(attack_test.statuses(b'HTTP/1.1 400 Bad Request\r\n\r\n{}HTTP/1.1 200 OK\r\n\r\n') == [400, 200],
       "every answer on one connection is read, so a smuggled request shows")
expect(attack_test.statuses(b"") == [], "a closed connection has no answer")
expect(attack_test.secrets_in(["gateway-1  | ok", "bff-1  | token=abc", "risk-1  | token=abc"],
                              {"token": r"token=\w+", "code": r"code=\d+"}) == {"token": "bff-1"},
       "a secret in a log names the service that wrote it first")

print("Delivery checks passed: release versions from commit types and per-service tags; build once, check, "
      "sign and attest before deploying by digest; secrets only in the Keychain and never on a command line; "
      "the runtime role, a backup and its restore drill before deploying; rollback to the previous digest keeping "
      "the data, or a stop; no tag after a failure; "
      "refusal with uncommitted changes, a failing image check, failing end-to-end tests or a failed restore drill, and in warning mode "
      "(DEC-012) a reported warning instead; "
      "the ZAP gate and the stack checks of the deployed-service tests; release notes and version consistency.")
