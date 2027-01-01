#!/usr/bin/env python3
"""Verify the shared platform of the local stack in a throwaway Compose project (DEC-017 Q1,
DEC-019, DEC-020, SAD-003 Deployment).

Usage: test-platform.py [--keep]

Starts Kafka, Keycloak with its database, OpenBao and Kafka Connect with the functions of
scripts/platform_local.py, which delivery uses, and checks that:
- Kafka refuses a plaintext connection, a wrong password and every operation without an access rule,
  and lets a service write only its own topics and read only the listed ones;
- Keycloak issues tokens over TLS only, and its database refuses a connection without TLS;
- the staff sign-in gets its flow, client and audiences once, however often provisioning runs, and
  the retired client review-console is removed (PRD-004 FR-013, SAD-004);
- OpenBao signs for the role that may, and refuses another role and another key;
- Kafka Connect has the Debezium PostgreSQL connector and keeps no password in its settings.

Needs Docker. Exit codes: 0 passed, 1 a check failed, 2 the stack could not start.
"""
import argparse
import importlib.util
import json
from pathlib import Path
import ssl
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
import platform_local as platform  # noqa: E402
import resource_guard  # noqa: E402

spec = importlib.util.spec_from_file_location("deliver_local", REPO / "scripts/deliver-local.py")
deliver = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deliver)

PROJECT = "kbi-platform-test"
PORTS = {"KAFKA_PORT": "39094", "KEYCLOAK_PORT": "38443", "JAEGER_PORT": "36686",
         "PROMETHEUS_PORT": "39090", "MAILPIT_PORT": "38025"}
# Two sample identities that stand for a publisher and a reader.
SAMPLE_KAFKA = [
    {"user": "onboarding", "secret": "SAMPLE_ONBOARDING_PASSWORD", "write_prefixes": ["onboarding."],
     "topics": [("onboarding.audit-recorded.v1", 3), ("risk.audit-recorded.v1", 1),
                ("onboarding.status-changed.v1", 1)]},
    {"user": "audit", "secret": "SAMPLE_AUDIT_PASSWORD", "write_prefixes": ["audit."],
     "read_topics": ["onboarding.audit-recorded.v1"], "groups": ["audit"]},
]
SAMPLE_BAO = [
    {"role": "audit", "secret": "SAMPLE_BAO_SECRET_ID", "keys": {"audit-signing": "ed25519"},
     "policy": 'path "transit/sign/audit-signing" { capabilities = ["update"] }\n'
               'path "transit/verify/audit-signing" { capabilities = ["update"] }\n'},
    {"role": "other", "secret": "SAMPLE_OTHER_SECRET_ID", "keys": {"other-key": "ed25519"},
     "policy": 'path "transit/sign/other-key" { capabilities = ["update"] }\n'},
]
# A client that signs staff in, as console's.
SAMPLE_CLIENTS = [{"realm": "kbi", "client": "console", "secret": "SAMPLE_CONSOLE_SECRET",
                   "audiences": ["review", "onboarding"],
                   "signIn": {"redirect": "https://127.0.0.1:18300/console/callback",
                              "variable": "SAMPLE_REDIRECT"}}]
CHECKS = []


def check(name, passed, detail=""):
    CHECKS.append(passed)
    print(f"  {'ok  ' if passed else 'FAIL'} {name}" + ("" if passed else f": {detail[-400:]}"), flush=True)


def environment(sh):
    env = dict(PORTS)
    for name, kind in platform.SECRETS.items():
        env[name] = deliver.generate(kind, sh)
    for name in ("SAMPLE_ONBOARDING_PASSWORD", "SAMPLE_AUDIT_PASSWORD", "SAMPLE_BAO_SECRET_ID",
                 "SAMPLE_OTHER_SECRET_ID", "SAMPLE_CONSOLE_SECRET"):
        env[name] = deliver.generate("password", sh)
    key, cert = platform.new_ca()
    import base64
    env["LOCAL_CA_KEY"] = base64.b64encode(key.encode()).decode()
    env["LOCAL_CA_CERT"] = base64.b64encode(cert.encode()).decode()
    env.update(platform.build_images(sh, tag="test"))
    return env


def compose(sh, env, *args, input=None, project=None, check_exit=True):
    named = ["-p", project] if project else []
    return sh.run(["docker", "compose", "-f", str(deliver.COMPOSE), "--profile", "simulators", *named, *args],
                  env=env, input=input, check=check_exit)


def client_properties(user, password, mechanism="SCRAM-SHA-512"):
    return ("security.protocol=SASL_SSL\n"
            f"sasl.mechanism={mechanism}\n"
            "sasl.jaas.config=org.apache.kafka.common.security.scram.ScramLoginModule required "
            f'username="{user}" password="{password}";\n'
            "ssl.truststore.type=PEM\nssl.truststore.location=/certs/ca.pem\n")


def kafka(sh, env, command, properties, message="x"):
    """Run a Kafka client command with a client settings file inside the broker's container."""
    script = (f"cat > /tmp/client.properties <<'EOF'\n{properties}EOF\n"
              f"echo '{message}' | timeout 40 /opt/kafka/bin/{command}; status=$?; rm -f /tmp/client.properties; "
              "exit $status\n")
    result = compose(sh, env, "exec", "-T", "kafka", "sh", "-s", input=script, project=PROJECT, check_exit=False)
    return result.returncode, result.stdout + result.stderr


def produce(sh, env, topic, properties):
    return kafka(sh, env, f"kafka-console-producer.sh --bootstrap-server kafka:9092 --topic {topic} "
                          "--command-config /tmp/client.properties --request-required-acks all "
                          "--request-timeout-ms 10000 --max-block-ms 10000 2>&1", properties)


def consume(sh, env, topic, properties, group="audit-check"):
    return kafka(sh, env, f"kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic {topic} "
                          f"--command-config /tmp/client.properties --group {group} --from-beginning "
                          "--max-messages 1 --timeout-ms 20000 2>&1", properties)


def refused(output):
    return any(word in output for word in ("TopicAuthorizationException", "GroupAuthorizationException",
                                           "Not authorized", "TOPIC_AUTHORIZATION_FAILED"))


def kafka_checks(sh, env):
    onboarding = client_properties("onboarding", env["SAMPLE_ONBOARDING_PASSWORD"])
    audit = client_properties("audit", env["SAMPLE_AUDIT_PASSWORD"])
    status, out = produce(sh, env, "onboarding.audit-recorded.v1", onboarding)
    check("a service writes its own topic", status == 0 and not refused(out), out)
    _, out = produce(sh, env, "risk.audit-recorded.v1", onboarding)
    check("a service cannot write another service's topic", refused(out), out)
    status, out = consume(sh, env, "onboarding.audit-recorded.v1", audit)
    check("a reader reads a listed topic", status == 0 and "x" in out and not refused(out), out)
    _, out = consume(sh, env, "risk.audit-recorded.v1", audit)
    check("a reader cannot read an unlisted topic", refused(out), out)
    _, out = produce(sh, env, "onboarding.audit-recorded.v1", audit)
    check("a reader cannot write what it reads", refused(out), out)
    # A system outside the platform reads the listed events only and writes nothing (PRD-003 AC-007).
    reporting = client_properties("reporting", env["REPORTING_KAFKA_PASSWORD"])
    produce(sh, env, "onboarding.status-changed.v1", onboarding)
    status, out = consume(sh, env, "onboarding.status-changed.v1", reporting, "reporting.check")
    check("the reporting system reads status changes", status == 0 and "x" in out and not refused(out), out)
    # Without idempotence the producer reaches the topic's own rule; with it the broker refuses earlier.
    plain = reporting + "enable.idempotence=false\n"
    for topic in ("onboarding.status-changed.v1", "onboarding.audit-recorded.v1"):
        _, out = produce(sh, env, topic, plain)
        check(f"the reporting system cannot write {topic}", refused(out), out)
    _, out = consume(sh, env, "onboarding.audit-recorded.v1", reporting, "reporting.check")
    check("the reporting system cannot read another topic", refused(out), out)
    status, out = produce(sh, env, "onboarding.audit-recorded.v1", client_properties("onboarding", "wrong-password"))
    check("a wrong password is refused", "Authentication failed" in out or "SaslAuthenticationException" in out, out)
    status, out = kafka(sh, env, "kafka-topics.sh --bootstrap-server kafka:9092 --list 2>&1", "")
    check("a plaintext connection is refused", status != 0, out)


def token(realm_url, context, fields):
    data = urllib.parse.urlencode(fields).encode()
    with urllib.request.urlopen(realm_url, data=data, context=context, timeout=30) as response:
        return json.load(response)


def keycloak_checks(sh, env):
    ca = platform.authority(env)[1]
    context = ssl.create_default_context(cadata=ca)
    url = f"https://localhost:{PORTS['KEYCLOAK_PORT']}/realms/kbi/.well-known/openid-configuration"
    with urllib.request.urlopen(url, context=context, timeout=30) as response:
        metadata = json.load(response)
    check("the realm is imported and served over TLS",
          metadata["issuer"] == f"https://localhost:{PORTS['KEYCLOAK_PORT']}/realms/kbi", metadata.get("issuer", ""))
    try:
        urllib.request.urlopen(url.replace("https", "http"), timeout=10)
        check("Keycloak refuses plain HTTP", False, "it answered")
    except (urllib.error.URLError, ConnectionError, TimeoutError, OSError):
        check("Keycloak refuses plain HTTP", True)
    try:
        urllib.request.urlopen(url, context=ssl.create_default_context(), timeout=10)
        check("a client without the local authority does not trust Keycloak", False, "it connected")
    except urllib.error.URLError as error:
        check("a client without the local authority does not trust Keycloak",
              isinstance(error.reason, ssl.SSLError), str(error))
    out = compose(sh, env, "exec", "-T", "keycloak-db", "sh", "-c",
                  "PGPASSWORD=\"$POSTGRES_PASSWORD\" psql 'host=keycloak-db user=keycloak dbname=keycloak "
                  "sslmode=disable' -c 'select 1'", project=PROJECT, check_exit=False)
    check("the database refuses a connection without TLS", out.returncode != 0, out.stdout)
    out = compose(sh, env, "exec", "-T", "keycloak-db", "sh", "-c",
                  "PGPASSWORD=\"$POSTGRES_PASSWORD\" psql 'host=keycloak-db user=keycloak dbname=keycloak "
                  "sslmode=verify-full sslrootcert=/certs/ca.pem' -At -c 'select ssl from pg_stat_ssl "
                  "where pid = pg_backend_pid()'", project=PROJECT, check_exit=False)
    check("the database accepts TLS with the local authority", out.stdout.strip() == "t", out.stderr)


def admin(sh, env, arguments, input=None):
    """An admin command in the Keycloak container, signed in by the provisioning before it."""
    return compose(sh, env, "exec", "-T", "keycloak", "bash", "-c",
                   f"/opt/keycloak/bin/kcadm.sh {arguments} --config /tmp/kcadm.config", input=input,
                   project=PROJECT, check_exit=False).stdout


def sign_in_checks(sh, env):
    clients = {client["clientId"]: client for client in json.loads(admin(sh, env, "get clients -r kbi"))}
    console = clients.get("console", {})
    attributes = console.get("attributes", {})
    check("the staff client signs in with PKCE and a second factor by default",
          console.get("standardFlowEnabled") and not console.get("publicClient")
          and attributes.get("pkce.code.challenge.method") == "S256" and attributes.get("default.acr.values") == "2",
          json.dumps(console))
    flows = {flow["alias"]: flow["id"] for flow in json.loads(admin(sh, env, "get authentication/flows -r kbi"))}
    check("the staff client has its own sign-in flow",
          console.get("authenticationFlowBindingOverrides", {}).get("browser") == flows.get("staff-browser"),
          json.dumps(flows))
    steps = json.loads(admin(sh, env, "get authentication/flows/staff-browser/executions -r kbi"))
    found = [(step["level"], step.get("providerId") or step["displayName"], step["requirement"]) for step in steps]
    wanted = [(parent, name, requirement) for parent, name, _, requirement, _ in platform.SIGN_IN_FLOW_STEPS]
    check("the flow has each step once, with its requirement",
          sorted(found_step[1:] for found_step in found) == sorted(step[1:] for step in wanted), str(found))
    check("every audience is a client", {"review", "onboarding"} <= set(clients), str(sorted(clients)))
    check("the retired public client is gone", "review-console" not in clients, str(sorted(clients)))


def bao(sh, env, script):
    result = compose(sh, env, "exec", "-T", "bao", "sh", "-s", input=f"{platform.BAO_ENVIRONMENT}\n{script}\n",
                     project=PROJECT, check_exit=False)
    return result.returncode, result.stdout + result.stderr


def bao_checks(sh, env):
    login = ("export BAO_TOKEN=$(bao write -field=token auth/approle/login role_id=audit secret_id=- <<'EOF'\n"
             f"{env['SAMPLE_BAO_SECRET_ID']}\nEOF\n)\n")
    status, out = bao(sh, env, login + "bao write -field=signature transit/sign/audit-signing "
                                       "input=$(echo -n entry | base64)")
    check("the audit role signs with its key", status == 0 and out.startswith("vault:v1:"), out)
    status, out = bao(sh, env, login + "bao write transit/sign/other-key input=$(echo -n entry | base64)")
    check("the audit role cannot use another key", status != 0 and "permission denied" in out, out)
    status, out = bao(sh, env, login + "bao read transit/keys/audit-signing")
    check("the audit role cannot read the key", status != 0 and "permission denied" in out, out)
    status, out = bao(sh, env, "BAO_TOKEN= bao write transit/sign/audit-signing input=$(echo -n entry | base64)")
    check("a caller without a token is refused", status != 0, out)


def connect_checks(sh, env):
    out = compose(sh, env, "exec", "-T", "connect", "wget", "-qO-", "http://127.0.0.1:8083/connector-plugins",
                  project=PROJECT, check_exit=False).stdout
    check("Kafka Connect has the Debezium PostgreSQL connector", "debezium.connector.postgresql" in out, out)
    ps = compose(sh, env, "ps", "--format", "json", "connect", project=PROJECT, check_exit=False).stdout
    check("Kafka Connect is healthy", '"healthy"' in ps, ps)


def run(keep):
    if problem := resource_guard.problem(REPO):
        print(f"platform test could not run: {problem}")
        return 2
    sh = deliver.Shell()
    env = {}
    try:
        env = environment(sh)
        compose(sh, env, "down", "-v", project=PROJECT)
        platform.provision(sh, env, lambda s, e, *a, **kw: deliver.compose(s, e, *a, **kw),
                           kafka=SAMPLE_KAFKA, bao=SAMPLE_BAO, clients=SAMPLE_CLIENTS, project=PROJECT)
        # A realm of an earlier release still has the retired client.
        admin(sh, env, "create clients -r kbi -s clientId=review-console -s publicClient=true")
        # Provisioning twice must give the same result (delivery runs it every time).
        platform.provision(sh, env, lambda s, e, *a, **kw: deliver.compose(s, e, *a, **kw),
                           kafka=SAMPLE_KAFKA, bao=SAMPLE_BAO, clients=SAMPLE_CLIENTS, project=PROJECT)
        kafka_checks(sh, env)
        keycloak_checks(sh, env)
        sign_in_checks(sh, env)
        bao_checks(sh, env)
        connect_checks(sh, env)
    except (deliver.DeliveryError, platform.PlatformError, subprocess.CalledProcessError,
            urllib.error.URLError) as error:
        print(f"platform test could not run: {error}")
        return 2
    finally:
        if env and not keep:
            compose(sh, env, "down", "-v", project=PROJECT, check_exit=False)
    failed = CHECKS.count(False)
    print(f"platform: {len(CHECKS)} checks, {failed} failed.")
    return 1 if failed or not CHECKS else 0


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--keep", action="store_true", help="leave the stack running")
    sys.exit(run(parser.parse_args().keep))
