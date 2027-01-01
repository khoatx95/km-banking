#!/usr/bin/env python3
"""Test a deployed service in a throwaway stack (DEC-013 K25).

Usage: test-deployed.py [service] [--image REF] [--all] [--keep]

1. Builds the image like scripts/check-image.py, unless --image names one.
2. Starts a throwaway Compose project, kbi-test-<service>, from deploy/local/compose.yaml on its own
   ports (the "test" settings of the service in scripts/deliver-local.py), with secrets generated in
   memory, and creates the database's runtime role. The persistent local deployment and its data
   are never touched. A service that uses the shared platform gets it in that stack too
   (scripts/platform_local.py): certificates of a fresh local authority, Kafka identities and access
   rules, its key-service role, the further identities of its "test" settings, and its outbox
   connector once it has started.
   A service without an API of its own names the one that uses it ("testedBy"): that stack runs,
   with the image given.
3. When the stack runs several services, checks that each database is reachable only from its own
   service (DEC-013 K9): another service's network cannot reach it, and another service's
   credentials are refused by it.
4. Runs the end-to-end tests (*E2E, REST Assured) against the stack, with <NAME>_E2E_BASE_URL of
   every service in it, <NAME>_E2E_KAFKA and <NAME>_E2E_MAILPIT_URL (the stack's Mailpit, which
   keeps the mails the services send): any failure fails. A service with "identity" settings also
   gets <NAME>_E2E_TOKEN_URL and, for each test caller, <NAME>_E2E_<CALLER>_CLIENT_ID and
   _CLIENT_SECRET: confidential clients with service accounts, created in the stack's Keycloak
   with secrets generated in memory. Tokens come from the client credentials grant.
5. With --all, then (they send arbitrary requests):
   - contract fuzzing with Schemathesis from the OpenAPI contract: a 5xx response or a response
     that breaks the contract fails;
   - the OWASP ZAP API scan with the contract: an alert of High risk fails, unless
     config/zap/exceptions.json accepts it with an unexpired entry that a decided record repeats
     in a fenced `zap-exception` block. Other alerts are reported only.
6. Removes the stack and its volumes, unless --keep. A stack an interrupted run left behind is
   removed before step 2. Nothing runs without enough free disk space and a Docker that answers
   (scripts/resource_guard.py).

Each service's "test" settings in SERVICES of scripts/deliver-local.py, all optional except the port:
"port" (published on 127.0.0.1), "testedBy",
"publish" (true for a service that publishes no port in the local stack, which is every service but
gateway: its test stack publishes "port"), "checks" (SQL on the service's database that must give true once the stack runs), "scheme" ("https"
when the service serves TLS), "env" (Compose variables of the test stack only), "kafka" (further Kafka
identities of the test stack, whose passwords the tests get), "files" (directories in the service's
container that must not be empty after the tests),
"dependencies" (services its stack also runs), "excluded" (Schemathesis options for operations the
fuzzer must not call), "identity" (the Keycloak container, realm, audience and test callers with
their realm roles; "users" and "staff" are people, the latter with a second factor; fuzzing and
the scan sign in as the first caller), "network" (the network on which the scan reaches the service; "services" by default) and
"previousRelease" (a path the previous release must answer with 200 on
the new schema; the readiness probe by default).

Reports go to build/reports/deployed/. Exit codes: 0 every suite passed, 1 a suite failed,
2 the stack could not start or a tool failed.
"""
import argparse
import base64
import importlib.util
import json
import os
from pathlib import Path
import secrets
import ssl
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

REPO = Path(__file__).resolve().parents[1]
REPORTS = REPO / "build/reports/deployed"
sys.path.insert(0, str(REPO / "scripts"))
import decision_records  # noqa: E402
import platform_local  # noqa: E402
import resource_guard  # noqa: E402

spec = importlib.util.spec_from_file_location("deliver_local", REPO / "scripts/deliver-local.py")
deliver = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deliver)

# Ports of the shared infrastructure in a throwaway stack, beside the persistent deployment.
PORTS = {"JAEGER_PORT": "26686", "PROMETHEUS_PORT": "29090", "KAFKA_PORT": "29094", "MAILPIT_PORT": "28025",
         "KEYCLOAK_PORT": "28180"}


def settings(service):
    """The test settings of a deployable service (scripts/deliver-local.py)."""
    return deliver.SERVICES[service].get("test", {})


def service_url(service):
    return f"{settings(service).get('scheme', 'http')}://127.0.0.1:{settings(service)['port']}"


def published_ports(services):
    """A Compose file that publishes, on 127.0.0.1 only, the services of the stack whose test
    settings say "publish": the local stack publishes none of them, and only this throwaway stack
    does, so that the suites reach them (SAD-004 Ports of the core services). Empty when none does.
    JSON is YAML, so no escaping is needed."""
    ports = {name: {"ports": [f"127.0.0.1:{settings(name)['port']}:8080"]}
             for name in services if settings(name).get("publish")}
    return json.dumps({"services": ports}) if ports else ""


def trusting(ca):
    """The TLS settings of a request: only the authority in the file `ca`, or the defaults."""
    return ssl.create_default_context(cafile=ca) if ca else None


def contract(service):
    return REPO / "services" / service / "api/openapi.yaml"


class SuiteError(Exception):
    pass


def zap_gate(report, exceptions, repo=REPO, out=print):
    """High-risk ZAP alerts that no valid exception accepts; others are reported only."""
    accepted = []
    for entry in exceptions:
        decision_records.require_unexpired(entry, "ZAP exception")
        decision_records.require_scope(repo, entry, "zap-exception", "ZAP exception")
        accepted.append((str(entry["pluginId"]), entry["uri"]))
    blocking, counts = [], {}
    for site in report.get("site", []):
        for alert in site.get("alerts", []):
            risk = {"3": "High", "2": "Medium", "1": "Low", "0": "Informational"}.get(str(alert.get("riskcode")), "?")
            counts[risk] = counts.get(risk, 0) + 1
            if risk != "High":
                continue
            for instance in alert.get("instances", []) or [{"uri": ""}]:
                if (str(alert.get("pluginid")), instance.get("uri", "")) in accepted:
                    out(f"  APPROVED {alert.get('name')} {instance.get('uri')}")
                else:
                    blocking.append(f"{alert.get('name')} ({alert.get('pluginid')}) at {instance.get('uri')}")
    out("ZAP alerts: " + (", ".join(f"{risk} {count}" for risk, count in sorted(counts.items())) or "none")
        + ". Gate (DEC-013 K25 Q2): High fails; the rest is reported only.")
    return blocking


def request(method, path, base, ca=None):
    try:
        with urllib.request.urlopen(urllib.request.Request(base + path, method=method), timeout=15,
                                    context=trusting(ca)) as response:
            return response.status
    except urllib.error.HTTPError as error:
        return error.code


def run(command, env=None, cwd=REPO, input=None):
    return subprocess.run(command, cwd=cwd, env={**os.environ, **(env or {})}, text=True, input=input)


def token_url(realm):
    # "localhost" is the host name the realm issues its tokens under.
    return f"https://localhost:{PORTS['KEYCLOAK_PORT']}/realms/{realm}/protocol/openid-connect/token"


def identity_clients(sh, env, project, identity):
    """Creates the test callers in the throwaway stack's own Keycloak and returns their client
    secrets by name. The administrator password stays in the container's environment, and the
    client secrets travel on stdin: neither appears on a command line."""
    def kcadm(arguments, input=None):
        script = ('KC_CLI_PASSWORD="$KEYCLOAK_ADMIN_PASSWORD" /opt/keycloak/bin/kcadm.sh '
                  f"{arguments} --config /tmp/kcadm.config")
        return deliver.compose(sh, env, "exec", "-T", identity["container"], "bash", "-c", script,
                               input=input, project=project)

    # Keycloak serves TLS only, with a certificate of the stack's own authority.
    deliver.compose(sh, env, "exec", "-T", identity["container"], "keytool", "-importcert", "-noprompt", "-alias",
                    "authority", "-file", "/certs/ca.pem", "-keystore", "/tmp/authority.p12", "-storetype", "PKCS12",
                    "-storepass", "changeit", project=project)
    kcadm("config truststore --trustpass changeit /tmp/authority.p12")
    kcadm("config credentials --server https://localhost:8443 --realm master --user admin")
    created = {}
    for name, roles in identity["clients"].items():
        created[name] = secrets.token_urlsafe(32)
        audience = {"name": "audience", "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
                    "config": {"included.custom.audience": identity["audience"], "access.token.claim": "true"}}
        kcadm(f"create clients -r {identity['realm']} -f -", input=json.dumps({
            "clientId": name, "secret": created[name], "enabled": True, "publicClient": False,
            "serviceAccountsEnabled": True, "standardFlowEnabled": False, "directAccessGrantsEnabled": False,
            # Longer than the suites take.
            "attributes": {"access.token.lifespan": "3600"}, "protocolMappers": [audience]}))
        for role in roles:
            kcadm(f"add-roles -r {identity['realm']} --uusername service-account-{name} --rolename {role}")
    return created


def identity_users(sh, env, project, identity):
    """Creates the people of the browser tests in the throwaway stack's Keycloak, after
    identity_clients signed in, and returns their passwords by name. The passwords travel on
    stdin."""
    created = {}
    for name in identity.get("users", []):
        created[name] = secrets.token_urlsafe(32)
        user = {"username": name, "enabled": True, "emailVerified": True, "email": f"{name}@example.test",
                "firstName": "End", "lastName": "To end",
                "credentials": [{"type": "password", "value": created[name], "temporary": False}]}
        script = (f"/opt/keycloak/bin/kcadm.sh create users -r {identity['realm']} -f - "
                  "--config /tmp/kcadm.config")
        deliver.compose(sh, env, "exec", "-T", identity["container"], "bash", "-c", script,
                        input=json.dumps(user), project=project)
    return created


def identity_staff(sh, env, project, identity):
    """Creates the people of a sign-in test in the throwaway stack's Keycloak, each with a password
    and a time-based second factor, after identity_clients signed in. Returns both by name. They
    travel on stdin."""
    def kcadm(arguments, input=None):
        script = f"/opt/keycloak/bin/kcadm.sh {arguments} --config /tmp/kcadm.config"
        return deliver.compose(sh, env, "exec", "-T", identity["container"], "bash", "-c", script,
                               input=input, project=project).stdout

    created = {}
    realm = identity["realm"]
    for name, roles in identity.get("staff", {}).items():
        password, factor = secrets.token_urlsafe(32), secrets.token_hex(16)
        kcadm(f"create users -r {realm} -f -", input=json.dumps({
            "username": name, "enabled": True, "emailVerified": True, "email": f"{name}@example.test",
            "firstName": "End", "lastName": "To end",
            "credentials": [
                {"type": "password", "value": password, "temporary": False},
                {"type": "otp", "secretData": json.dumps({"value": factor}),
                 "credentialData": json.dumps({"subType": "totp", "digits": 6, "period": 30,
                                               "algorithm": "HmacSHA1"})}]}))
        found = kcadm(f"get users -r {realm} -q username={name} --fields id --format csv --noquotes").strip()
        # The realm asks a new person to set up a second factor; these have one.
        kcadm(f"update users/{found} -r {realm} -s 'requiredActions=[]'")
        for role in roles:
            kcadm(f"add-roles -r {realm} --uusername {name} --rolename {role}")
        created[name] = {"PASSWORD": password, "TOTP": factor}
    return created


def console_tests(service, users, env):
    """The browser tests of a service's web console (services/<name>/console), in the installed
    Chrome with a virtual authenticator. The console is opened by the name "localhost": passkeys
    need a host name."""
    console = REPO / "services" / service / "console"
    if not (console / "e2e").is_dir() or not users:
        return []
    name, password = next(iter(users.items()))
    env = {**env, "CONSOLE_E2E_URL": f"http://localhost:{settings(service)['port']}",
           "CONSOLE_E2E_USER": name, "CONSOLE_E2E_PASSWORD": password}
    for command in (["npm", "ci", "--no-audit", "--no-fund"], ["npx", "--no-install", "playwright", "test"]):
        if run(command, env=env, cwd=console).returncode != 0:
            return ["console tests"]
    return []


def access_token(identity, clients, ca=None, name=None):
    """A token of the test caller `name`, or of the first one, for the suites that send one header
    with every request."""
    name = name or next(iter(identity["clients"]))
    form = urllib.parse.urlencode({"grant_type": "client_credentials", "client_id": name,
                                   "client_secret": clients[name]}).encode()
    with urllib.request.urlopen(token_url(identity["realm"]), data=form, timeout=15,
                                context=trusting(ca)) as response:
        return json.load(response)["access_token"]


def end_to_end(service, env):
    result = run(["./mvnw", "--batch-mode", "--no-transfer-progress", "-Pe2e", "test-compile",
                  "failsafe:integration-test@e2e", "failsafe:verify@e2e"], env=env, cwd=REPO / "services" / service)
    return [] if result.returncode == 0 else ["end-to-end tests"]


def fuzz(service, token=None, ca=None):
    schemathesis = subprocess.run([sys.executable, str(REPO / "scripts/tools.py"), "path", "schemathesis"],
                                  text=True, capture_output=True, check=True).stdout.strip()
    REPORTS.mkdir(parents=True, exist_ok=True)
    result = run([schemathesis, "run", str(contract(service)), "--url", service_url(service),
                  "--checks", "not_a_server_error,status_code_conformance,content_type_conformance,"
                              "response_headers_conformance,response_schema_conformance",
                  "--max-examples", "25", "--report", "junit", "--report-dir", str(REPORTS / "schemathesis" / service),
                  *(["--tls-verify", ca] if ca else []),
                  # A token of the throwaway stack, worthless once the stack is removed.
                  *(["--header", f"Authorization: Bearer {token}"] if token else []),
                  *settings(service).get("excluded", [])])
    return [] if result.returncode == 0 else ["contract fuzzing"]


# ZAP's own port, below the ephemeral range. Without -P the scan picks a free port of that range and
# binds it only after it has downloaded add-ons, whose connections can take it first.
ZAP_PORT = 8090


def dast(service, project, token=None):
    image = json.loads((REPO / "config/tools/tools.json").read_text())["zap"]["image"]
    name = f"kbi-zap-{os.getpid()}"
    # The contract arrives on stdin and the report is copied out: nothing from the host is mounted.
    script = ("mkdir -p /zap/wrk && cat > /zap/wrk/openapi.yaml && /zap/zap-api-scan.py -t /zap/wrk/openapi.yaml "
              f"-f openapi -O {settings(service).get('scheme', 'http')}://{service}:8080 -J zap.json -I -P {ZAP_PORT}")
    document = contract(service).read_text()
    try:
        # ZAP adds this header to its requests; the value comes from this process's environment.
        authorization = ["-e", "ZAP_AUTH_HEADER_VALUE"] if token else []
        network = f"{project}_{settings(service).get('network', 'services')}"
        run(["docker", "run", "-i", "--name", name, "--network", network, *authorization,
             "--entrypoint", "sh", image, "-c", script], input=document,
            env={"ZAP_AUTH_HEADER_VALUE": f"Bearer {token}"} if token else None)
        REPORTS.mkdir(parents=True, exist_ok=True)
        copied = run(["docker", "cp", f"{name}:/zap/wrk/zap.json", str(REPORTS / f"zap-{service}.json")])
        if copied.returncode != 0:
            raise SuiteError("the ZAP scan produced no report")
    finally:
        subprocess.run(["docker", "rm", "-f", name], capture_output=True)
    report = json.loads((REPORTS / f"zap-{service}.json").read_text())
    exceptions = json.loads((REPO / "config/zap/exceptions.json").read_text())
    blocking = zap_gate(report, exceptions)
    for finding in blocking:
        print(f"  FAIL {finding}")
    return ["DAST"] if blocking else []


def database_probe(project, network, host, command, password=None):
    """Exit code of a PostgreSQL client in a one-off container on one of the stack's networks; the
    password comes from this process's environment, never from a command line."""
    env = {**os.environ, "PGPASSWORD": password} if password else None
    return subprocess.run(["docker", "run", "--rm", "--network", f"{project}_{network}", "-e", "PGPASSWORD",
                           deliver.DATABASE_IMAGE, *command, "-h", host], env=env, capture_output=True).returncode


def stack_checks(service, project, env, sh, wait=time.sleep, attempts=30):
    """What only the running stack shows, asked of the service's database."""
    failures = []
    for check in settings(service).get("checks", []):
        database = deliver.SERVICES[service]["database"]
        for attempt in range(attempts):
            if deliver.psql(sh, env, database, check["sql"], project=project) == "t":
                print(f"  {check['name']}")
                break
            if attempt + 1 < attempts:
                wait(2)
        else:
            failures.append(check["name"])
    return failures


def data_isolation(project, env, services):
    """Each database is reachable only from its own service (DEC-013 K9, ARCH-011, ARCH-DB-008,
    STD-ARCH-06): from another service's data network it cannot be reached, and with another
    service's credentials it refuses the login. Positive controls make sure a refusal is not just
    a broken probe. Returns the failed suites."""
    failures = []
    databases = {name: deliver.SERVICES[name]["database"] for name in services if "database" in deliver.SERVICES[name]}
    for owner, own in databases.items():
        if database_probe(project, own["network"], own["container"], ["pg_isready", "-t", "5"]) != 0:
            failures.append(f"{owner}'s database is not reachable on its own network")
        login = ["psql", "-v", "ON_ERROR_STOP=1", "-d", own["name"], "-c", "select 1"]
        if database_probe(project, own["network"], own["container"], login + ["-U", own["runtime"]],
                          env[own["runtimeSecret"]]) != 0:
            failures.append(f"{owner}'s runtime role cannot log in to its own database")
        for other, theirs in databases.items():
            if other == owner:
                continue
            if database_probe(project, theirs["network"], own["container"], ["pg_isready", "-t", "5"]) == 0:
                failures.append(f"{other}'s network reaches {owner}'s database")
            for role, secret in ((theirs["runtime"], theirs["runtimeSecret"]), (theirs["owner"], theirs["ownerSecret"])):
                if database_probe(project, own["network"], own["container"], login + ["-U", role], env[secret]) == 0:
                    failures.append(f"{other}'s role {role} logs in to {owner}'s database")
    for failure in failures:
        print(f"  FAIL {failure}")
    if len(databases) > 1 and not failures:
        print(f"  databases isolated: {', '.join(databases)}")
    return ["data isolation"] if failures else []


def filled_directories(service, project, env, sh):
    """The directories of the service's "files" settings that hold nothing after the tests."""
    failures = []
    for path in settings(service).get("files", []):
        with tempfile.TemporaryDirectory(prefix="kbi-files-") as temporary:
            copy = Path(temporary) / "copy"
            deliver.compose(sh, env, "cp", f"{service}:{path}", str(copy), project=project)
            if not any(copy.iterdir()):
                print(f"  FAIL {path} of {service} is empty")
                failures.append(f"files in {path}")
            else:
                print(f"  {path} holds files")
    return failures


def previous_release(service, project, env, sh, previous, ca=None):
    """The previous release against the schema the new one migrated (DEC-013 K32 Q2): it must become
    ready and answer its check path. Returns the failed suites."""
    print(f"{service}: previous release {previous} against the new schema", flush=True)
    config = deliver.SERVICES[service]
    deliver.compose(sh, env, "stop", service, project=project)
    env[config["image"]] = previous
    try:
        deliver.compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", service, project=project)
    except deliver.DeliveryError as error:
        print(f"{service}: the previous release does not work against the new schema: {error}")
        return ["previous release"]
    check = settings(service).get("previousRelease", "/actuator/health/readiness")
    status = request("GET", check, service_url(service), ca)
    if status != 200:
        print(f"{service}: the previous release cannot answer {check} on the new schema ({status})")
        return ["previous release"]
    return []


def stack_environment(sh, images, temporary):
    """The environment of a throwaway stack of the services in `images` (name to image reference):
    fresh secrets and a fresh local authority. Returns it, the authority's file, if the platform is
    used, and the Kafka identities of the tests."""
    env = {**PORTS, **{f"{name.upper().replace('-', '_')}_PORT": settings(name)["port"] for name in deliver.SERVICES},
           **{k: v for s in deliver.SERVICES.values() for k, v in s["settings"].items()}}
    for other in deliver.SERVICES.values():
        for name, kind in other["secrets"].items():
            env[name] = deliver.generate(kind, sh)
        env[other["image"]] = "scratch"
    deliver.derived(env, sh)
    for name, ref in images.items():
        env[deliver.SERVICES[name]["image"]] = ref
    used = [name for name in images if "platform" in deliver.SERVICES[name]]
    test_identities = [spec for name in used for spec in settings(name).get("kafka", [])]
    ca = None
    if used:
        for name, kind in platform_local.SECRETS.items():
            env[name] = deliver.generate(kind, sh)
        for spec in test_identities:
            env[spec["secret"]] = deliver.generate("password", sh)
        for name in used:
            env.update(settings(name).get("env", {}))
        key, certificate = platform_local.new_ca()
        env.update(zip(platform_local.CA_NAMES,
                       (base64.b64encode(pem.encode()).decode() for pem in (key, certificate))))
        ca = str(Path(temporary) / "ca.pem")
        Path(ca).write_text(certificate)
        env.update(platform_local.build_images(sh, tag="test"))
    if published := published_ports(images):
        override = Path(temporary) / "ports.yaml"
        override.write_text(published)
        env[deliver.OVERRIDE] = str(override)
    return env, ca, test_identities


def start_stack(sh, env, images, project, test_identities):
    """Start the services of `images` from nothing, with the platform, databases and connectors."""
    used = [name for name in images if "platform" in deliver.SERVICES[name]]
    # An interrupted run leaves its stack behind, with volumes that refuse this run's passwords.
    deliver.compose(sh, env, "down", "-v", project=project)
    if any(deliver.SERVICES[name].get("socket") for name in images):
        env["DOCKER_SOCKET_GID"] = deliver.socket_group(sh)
    if used:
        platforms = [deliver.SERVICES[name]["platform"] for name in used]
        platform_local.provision(sh, env, deliver.compose,
                                 kafka=[needs["kafka"] for needs in platforms if "kafka" in needs]
                                 + test_identities,
                                 bao=[needs["bao"] for needs in platforms if "bao" in needs],
                                 services=[name for name in used if "database" in deliver.SERVICES[name]],
                                 stateless=[name for name in used if "database" not in deliver.SERVICES[name]],
                                 clients=[needs["keycloak"] for needs in platforms if "keycloak" in needs],
                                 project=project,
                                 stores=[objects["container"] for name in used
                                         if (objects := deliver.SERVICES[name].get("objects")) and objects.get("tls")])
    for name in images:
        if not (database := deliver.SERVICES[name].get("database")):
            continue
        deliver.compose(sh, env, "up", "-d", "--wait", database["container"], project=project)
        deliver.provision_runtime_role(sh, env, database, project=project)
        if objects := deliver.SERVICES[name].get("objects"):
            deliver.provision_bucket(sh, env, objects, project=project)
    deliver.provision_prometheus(sh, env, project=project)
    for name in images:
        deliver.compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", name, project=project)
        if deliver.SERVICES[name].get("platform", {}).get("connector"):
            platform_local.register_connector(
                sh, env, deliver.compose, name,
                platform_local.connector_config(name, deliver.SERVICES[name]["database"]), project=project)


def test_service(service, image, everything, keep, previous=None, given=None):
    """Run the suites against one service in its throwaway stack; returns 0, 1 or 2. `given` names the
    images of dependencies that are built already."""
    if tester := settings(service).get("testedBy"):
        # It has no API to fuzz or scan and no schema for a previous release to meet.
        print(f"{service}: tested in the stack of {tester}")
        return test_service(tester, None, False, keep, given={service: image} if image else None)
    config, sh = deliver.SERVICES[service], deliver.Shell()
    images = {}
    for name in settings(service).get("dependencies", []) + [service]:
        built = image if name == service else (given or {}).get(name)
        images[name] = built or f"kbi-check/{name}:latest"
        if not built and run(
                ["docker", "build", "--quiet", "-f", f"services/{name}/Dockerfile", "-t", images[name], "."]).returncode:
            return 2
    project = f"kbi-test-{service}"
    env, test_identities, temporary = None, [], tempfile.TemporaryDirectory(prefix="kbi-deployed-")
    ca, failed = None, []
    try:
        env, ca, test_identities = stack_environment(sh, images, temporary.name)
        start_stack(sh, env, images, project, test_identities)
        print(f"{service}: throwaway stack {project} at {service_url(service)}", flush=True)
        if len(images) > 1:
            failed += data_isolation(project, env, list(images))
        e2e = {spec["secret"]: env[spec["secret"]] for spec in test_identities}
        for name in images:
            e2e[f"{name.upper()}_E2E_BASE_URL"] = service_url(name)
            e2e[f"{name.upper()}_E2E_KAFKA"] = "127.0.0.1:" + PORTS["KAFKA_PORT"]
            e2e[f"{name.upper()}_E2E_MAILPIT_URL"] = "http://127.0.0.1:" + PORTS["MAILPIT_PORT"]
            if ca:
                e2e[f"{name.upper()}_E2E_CA"] = ca
        identity = settings(service).get("identity")
        clients = identity_clients(sh, env, project, identity) if identity else {}
        if identity:
            prefix = f"{service.upper()}_E2E"
            e2e[f"{prefix}_TOKEN_URL"] = token_url(identity["realm"])
            for name, secret in clients.items():
                caller = name.removeprefix("e2e-").upper().replace("-", "_")
                e2e[f"{prefix}_{caller}_CLIENT_ID"] = name
                e2e[f"{prefix}_{caller}_CLIENT_SECRET"] = secret
        users = identity_users(sh, env, project, identity) if identity else {}
        for name, factors in (identity_staff(sh, env, project, identity) if identity else {}).items():
            caller = name.removeprefix("e2e-").upper().replace("-", "_")
            for kind, value in factors.items():
                e2e[f"{service.upper()}_E2E_{caller}_{kind}"] = value
        failed += end_to_end(service, e2e)
        failed += console_tests(service, users, e2e)
        # After the tests, which give the service's jobs time to run and data to work on.
        failed += stack_checks(service, project, env, sh)
        failed += filled_directories(service, project, env, sh)
        # Fuzzing and the scan send arbitrary requests, so they run after the workflows.
        if everything:
            # A service whose identity lists no caller takes no bearer token.
            token = access_token(identity, clients, ca) if clients else None
            # A role reaches only its own operations, so each listed caller fuzzes in turn.
            for name in (identity or {}).get("fuzzers", [None]):
                failed += fuzz(service, access_token(identity, clients, ca, name) if name else token, ca)
            failed += dast(service, project, token)
        # Without a database there is no migrated schema that a previous release would have to meet.
        if previous and not failed and "database" in config:
            failed += previous_release(service, project, env, sh, previous, ca)
    except (deliver.DeliveryError, platform_local.PlatformError, SuiteError, subprocess.CalledProcessError,
            urllib.error.URLError) as error:
        print(f"{service}: deployed tests could not run: {error}")
        return 2
    finally:
        if not keep and env:
            try:
                deliver.compose(sh, env, "down", "-v", project=project)
            except deliver.DeliveryError as error:
                print(f"{service}: the stack {project} was not removed: {error}")
        temporary.cleanup()
    print(f"{service}: deployed tests passed." if not failed else f"{service}: failed: {', '.join(failed)}")
    return 1 if failed else 0


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("service", nargs="?", help="one service; every deployable service by default")
    parser.add_argument("--image", help="test this image instead of building one (needs a service)")
    parser.add_argument("--all", action="store_true", help="also run contract fuzzing and the ZAP scan")
    parser.add_argument("--keep", action="store_true", help="leave the stack running")
    parser.add_argument("--previous", help="then run this previous release against the migrated schema (DEC-013 K32)")
    args = parser.parse_args(argv)
    testable = [s for s in deliver.SERVICES if contract(s).is_file() or settings(s).get("testedBy")]
    # A service with "testedBy" runs in the other's stack, so it needs no run of its own.
    services = [args.service] if args.service else [s for s in testable if contract(s).is_file()]
    if (args.image or args.previous) and not args.service:
        parser.error("--image and --previous need a service")
    unknown = [s for s in services if s not in testable]
    if unknown:
        print(f"unknown service {', '.join(unknown)}")
        return 2
    if not services:
        print("No deployable service: nothing to test.")
        return 0
    if problem := resource_guard.problem(REPO):
        print(f"deployed tests could not run: {problem}")
        return 2
    return max(test_service(service, args.image, args.all, args.keep, args.previous) for service in services)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
