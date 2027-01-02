"""The shared platform of the local stack: the local certificate authority, the Kafka access rules,
OpenBao and Kafka Connect (DEC-017 Q1, DEC-019, DEC-020, SAD-003 Deployment).

Delivery (scripts/deliver-local.py), the throwaway test stack (scripts/test-deployed.py) and the
platform test (scripts/test-platform.py) use the same functions, so the tested stack is the
delivered one. Secrets travel on standard input or in the environment of a process, never on a
command line, and are never written to the host's file system.
"""
import base64
import io
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile

REPO = Path(__file__).resolve().parents[1]
LOCAL = REPO / "deploy/local"

# Platform secrets and their kinds (scripts/deliver-local.py generate). The certificate authority
# is a pair and is handled by ensure_ca.
SECRETS = {
    "KEYCLOAK_ADMIN_PASSWORD": "password",
    "KEYCLOAK_DB_PASSWORD": "password",
    "BAO_STATIC_KEY": "aes256",
    "BAO_PROVISIONER_SECRET_ID": "password",
    "CONNECT_KAFKA_PASSWORD": "password",
    # The simulated providers of integration (DEC-024): the credential it calls them with and the key
    # they sign callbacks with.
    "SIMULATOR_CREDENTIAL": "password",
    "SIMULATOR_CALLBACK_KEY": "password",
}
# Systems outside the platform that only read the listed domain events, each with an identity of its own
# (PRD-003 FR-010, SAD-003 Contracts). Their consumer groups start with their name and a dot.
READERS = ("crm", "fraud", "reporting")
READER_TOPICS = ["onboarding.status-changed.v1"]
SECRETS |= {f"{name.upper()}_KAFKA_PASSWORD": "password" for name in READERS}
CA_NAMES = ("LOCAL_CA_KEY", "LOCAL_CA_CERT")
SAFE = re.compile(r"^[A-Za-z0-9+/=_.-]+$")
# Images built from deploy/local/<directory>/Dockerfile and the Compose variable that names each.
IMAGES = {"KEYCLOAK_IMAGE": "keycloak", "CONNECT_IMAGE": "connect", "SIMULATOR_IMAGE": "simulator",
          "TEST_CLIENT_IMAGE": "test-client"}
# Images whose Dockerfile is elsewhere. Every container of the Compose file that mounts a platform
# volume needs an image, also the test client, which runs on demand only (SAD-004).
SOURCES = {"test-client": REPO / "tools/test-client"}
# Containers of the platform, in start order; "connect" starts after its Kafka users exist.
SERVERS = ["kafka", "keycloak-db", "keycloak", "bao", "simulator"]
CONNECT_TOPICS = [("connect.configs", 1), ("connect.offsets", 3), ("connect.status", 3)]
# The image of the one-off containers that write volumes; it has sh, tar and base64.
WRITER_IMAGE = "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73"
# Owners of the files inside the volumes, by the user of the image that reads them.
KAFKA_UID, KEYCLOAK_UID, BAO_UID, BAO_GID, POSTGRES_UID = 1000, 1000, 100, 1000, 70
# The non-root user of the distroless service images.
SERVICE_UID = 65532
STORE_UID = 1000  # the user "seaweed" of the object store's image
JAEGER_UID, PROMETHEUS_UID = 10001, 65534
# Prometheus serves and answers its own probe over TLS only, so no metric travels in the clear
# (PRD-003 NFR-006); the file names are relative to this directory of the certificate volume.
PROMETHEUS_WEB = b"tls_server_config:\n  cert_file: tls.crt\n  key_file: tls.key\n  min_version: TLS12\n"
PROMETHEUS_PROBE = b"tls_config:\n  ca_file: ca.pem\n"


class PlatformError(Exception):
    pass


def openssl(arguments, input=None):
    result = subprocess.run(["openssl", *arguments], input=input, capture_output=True, text=True, timeout=120)
    if result.returncode != 0:
        raise PlatformError(f"openssl {arguments[0]} failed: {result.stderr.strip()[-300:]}")
    return result.stdout


def new_ca():
    """A new certificate authority: (private key PEM, certificate PEM)."""
    with tempfile.TemporaryDirectory(prefix="kbi-ca-") as temporary:
        directory = Path(temporary)
        openssl(["req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:P-256", "-nodes",
                 "-keyout", str(directory / "ca.key"), "-out", str(directory / "ca.pem"), "-days", "3650",
                 "-subj", "/CN=kbi local certificate authority",
                 "-addext", "basicConstraints=critical,CA:TRUE",
                 "-addext", "keyUsage=critical,keyCertSign,cRLSign"])
        return (directory / "ca.key").read_text(), (directory / "ca.pem").read_text()


def issue(ca_key, ca_cert, name, sans):
    """A server certificate for the DNS names and IP addresses in `sans`: (key PEM, certificate PEM)."""
    with tempfile.TemporaryDirectory(prefix="kbi-cert-") as temporary:
        directory = Path(temporary)
        (directory / "ca.key").write_text(ca_key)
        (directory / "ca.pem").write_text(ca_cert)
        names = ",".join(("IP:" if san[0].isdigit() else "DNS:") + san for san in sans)
        (directory / "ext").write_text(
            f"subjectAltName={names}\nbasicConstraints=critical,CA:FALSE\n"
            "keyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\n")
        openssl(["req", "-new", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:P-256", "-nodes",
                 "-keyout", str(directory / "server.key"), "-out", str(directory / "server.csr"),
                 "-subj", f"/CN={name}"])
        openssl(["x509", "-req", "-in", str(directory / "server.csr"), "-CA", str(directory / "ca.pem"),
                 "-CAkey", str(directory / "ca.key"), "-CAcreateserial", "-days", "825",
                 "-extfile", str(directory / "ext"), "-out", str(directory / "server.pem")])
        return (directory / "server.key").read_text(), (directory / "server.pem").read_text()


def ensure_ca(sh, env, say):
    """The authority of the local stack, created once and kept in the Keychain as Base64."""
    key, cert = (sh.keychain_get(name) for name in CA_NAMES)
    if not (key and cert):
        key, cert = (base64.b64encode(value.encode()).decode() for value in new_ca())
        sh.keychain_set(CA_NAMES[0], key)
        sh.keychain_set(CA_NAMES[1], cert)
        say("  created the local certificate authority in the Keychain (kbi-local/LOCAL_CA_*)")
    env[CA_NAMES[0]], env[CA_NAMES[1]] = key, cert


def authority(env):
    return tuple(base64.b64decode(env[name]).decode() for name in CA_NAMES)


def write_volume(sh, volume, files):
    """Replace the content of a named volume with `files`: (path, data, mode, uid, gid). The files
    travel as a tar on standard input; nothing is mounted from the host."""
    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w") as archive:
        for path, data, mode, uid, gid in files:
            info = tarfile.TarInfo(path)
            info.size, info.mode, info.uid, info.gid = len(data), mode, uid, gid
            archive.addfile(info, io.BytesIO(data))
    sh.run(["docker", "run", "--rm", "-i", "--network", "none", "--entrypoint", "sh",
            "-v", f"{volume}:/target", WRITER_IMAGE, "-c",
            "find /target -mindepth 1 -delete && base64 -d | tar -x -C /target"],
           input=base64.b64encode(buffer.getvalue()).decode("ascii"))


def hba_rules():
    """Only TLS connections with a password, except over the local socket inside the container."""
    return ("local   all all                trust\n"
            "hostssl all all         all    scram-sha-256\n"
            "hostssl replication all all    scram-sha-256\n"
            "hostnossl all all       all    reject\n")


def database_certificates(ca_key, ca_cert, host):
    """The files of a database's certificate volume."""
    key, cert = issue(ca_key, ca_cert, host, [host, "localhost", "127.0.0.1"])
    return [("server.crt", cert.encode(), 0o444, POSTGRES_UID, POSTGRES_UID),
            ("server.key", key.encode(), 0o400, POSTGRES_UID, POSTGRES_UID),
            ("ca.pem", ca_cert.encode(), 0o444, POSTGRES_UID, POSTGRES_UID),
            ("pg_hba.conf", hba_rules().encode(), 0o444, POSTGRES_UID, POSTGRES_UID)]


def platform_volumes(env):
    """The certificate and configuration volumes of the platform, with their files."""
    ca_key, ca_cert = authority(env)
    ca = ca_cert.encode()
    kafka_key, kafka_cert = issue(ca_key, ca_cert, "kafka", ["kafka", "localhost", "127.0.0.1"])
    keycloak_key, keycloak_cert = issue(ca_key, ca_cert, "keycloak", ["keycloak", "localhost", "127.0.0.1"])
    bao_key, bao_cert = issue(ca_key, ca_cert, "bao", ["bao", "localhost", "127.0.0.1"])
    simulator_key, simulator_cert = issue(ca_key, ca_cert, "simulator",
                                          ["simulator", "simulator-phone", "localhost", "127.0.0.1"])
    return {
        "simulator-certs": [("tls.crt", simulator_cert.encode(), 0o444, SERVICE_UID, SERVICE_UID),
                            ("tls.key", simulator_key.encode(), 0o400, SERVICE_UID, SERVICE_UID),
                            ("ca.pem", ca, 0o444, SERVICE_UID, SERVICE_UID)],
        # The test client trusts this authority and nothing else (PRD-004 FR-019).
        "test-client-certs": [("ca.pem", ca, 0o444, SERVICE_UID, SERVICE_UID)],
        "kafka-certs": [("keystore.pem", (kafka_key + kafka_cert).encode(), 0o400, KAFKA_UID, KAFKA_UID),
                        ("ca.pem", ca, 0o444, KAFKA_UID, KAFKA_UID)],
        "keycloak-certs": [("tls.crt", keycloak_cert.encode(), 0o444, KEYCLOAK_UID, 0),
                           ("tls.key", keycloak_key.encode(), 0o400, KEYCLOAK_UID, 0),
                           ("ca.pem", ca, 0o444, KEYCLOAK_UID, 0)],
        "keycloak-import": [("realm.json", (LOCAL / "keycloak/realm.json").read_bytes(), 0o444, KEYCLOAK_UID, 0)],
        "keycloak-db-certs": database_certificates(ca_key, ca_cert, "keycloak-db"),
        "bao-config": [("config.hcl", (LOCAL / "bao/config.hcl").read_bytes(), 0o444, BAO_UID, BAO_GID),
                       ("tls.crt", bao_cert.encode(), 0o444, BAO_UID, BAO_GID),
                       ("tls.key", bao_key.encode(), 0o400, BAO_UID, BAO_GID),
                       ("ca.pem", ca, 0o444, BAO_UID, BAO_GID)],
        "connect-config": [("worker.properties", (LOCAL / "connect/worker.properties").read_bytes(), 0o444,
                            KAFKA_UID, KAFKA_UID),
                           ("ca.pem", ca, 0o444, KAFKA_UID, KAFKA_UID)],
    }


def telemetry_volumes(env):
    """The certificate volumes of the trace store and the metrics server, which the services send to."""
    ca_key, ca_cert = authority(env)
    volumes = {}
    for name, uid in (("jaeger", JAEGER_UID), ("prometheus", PROMETHEUS_UID)):
        key, cert = issue(ca_key, ca_cert, name, [name, "localhost", "127.0.0.1"])
        volumes[f"{name}-certs"] = [("tls.crt", cert.encode(), 0o444, uid, uid),
                                    ("tls.key", key.encode(), 0o400, uid, uid),
                                    ("ca.pem", ca_cert.encode(), 0o444, uid, uid)]
    volumes["prometheus-certs"] += [("web.yml", PROMETHEUS_WEB, 0o444, PROMETHEUS_UID, PROMETHEUS_UID),
                                    ("client.yml", PROMETHEUS_PROBE, 0o444, PROMETHEUS_UID, PROMETHEUS_UID)]
    return volumes


def server_volume(env, name):
    """The certificate volume of a delivered service."""
    ca_key, ca_cert = authority(env)
    key, cert = issue(ca_key, ca_cert, name, [name, "localhost", "127.0.0.1"])
    return {f"{name}-certs": [("tls.crt", cert.encode(), 0o444, SERVICE_UID, SERVICE_UID),
                              ("tls.key", key.encode(), 0o400, SERVICE_UID, SERVICE_UID),
                              ("ca.pem", ca_cert.encode(), 0o444, SERVICE_UID, SERVICE_UID)]}


def service_volumes(env, name):
    """The certificate volumes of a delivered service and of its database <name>-db."""
    ca_key, ca_cert = authority(env)
    return server_volume(env, name) | {f"{name}-db-certs": database_certificates(ca_key, ca_cert, f"{name}-db")}


def store_volume(env, name):
    """The certificate volume of a service's object store <name>."""
    ca_key, ca_cert = authority(env)
    key, cert = issue(ca_key, ca_cert, name, [name, "localhost", "127.0.0.1"])
    return {f"{name}-certs": [("tls.crt", cert.encode(), 0o444, STORE_UID, STORE_UID),
                              ("tls.key", key.encode(), 0o400, STORE_UID, STORE_UID),
                              ("ca.pem", ca_cert.encode(), 0o444, STORE_UID, STORE_UID)]}


def build_images(sh, tag="latest"):
    """Build the platform images; returns the Compose variables that name them."""
    images = {}
    plugin = sh.run([sys.executable, str(REPO / "scripts/tools.py"), "path", "debezium-postgres"]).stdout.strip()
    with tempfile.TemporaryDirectory(prefix="kbi-connect-") as temporary:
        context = Path(temporary)
        shutil.copy(LOCAL / "connect/Dockerfile", context / "Dockerfile")
        shutil.copytree(plugin, context / "debezium-connector-postgres")
        for variable, directory in IMAGES.items():
            images[variable] = f"kbi-local/{directory}:{tag}"
            source = str(context if directory == "connect" else SOURCES.get(directory, LOCAL / directory))
            sh.run(["docker", "build", "--quiet", "-t", images[variable], source])
    return images


KAFKA = "/opt/kafka/bin/"
ADMIN = "--bootstrap-server localhost:9091"


def kafka_access(spec):
    """Shell lines that declare the topics and access rules of one Kafka user (SAD-003 Security):
    spec has "user", "write_prefixes", "read_topics", "topics" (name, partitions), "groups" and,
    for Kafka Connect's own identity, "internal_prefix"."""
    lines = []
    for name, partitions in spec.get("topics", []):
        compact = " --config cleanup.policy=compact" if name.startswith("connect.") else ""
        lines.append(f"{KAFKA}kafka-topics.sh {ADMIN} --create --if-not-exists --topic {name} "
                     f"--partitions {partitions} --replication-factor 1{compact}")
    user = f"--allow-principal User:{spec['user']}"
    for prefix in spec.get("write_prefixes", []):
        lines.append(f"{KAFKA}kafka-acls.sh {ADMIN} --add {user} --operation Write --operation Describe "
                     f"--topic {prefix} --resource-pattern-type prefixed")
    if spec.get("read_topics"):
        # One call for all of them: each run of the tool starts a JVM.
        topics = " ".join(f"--topic {name}" for name in spec["read_topics"])
        lines.append(f"{KAFKA}kafka-acls.sh {ADMIN} --add {user} --operation Read --operation Describe {topics}")
    for prefix in spec.get("internal_prefix", []):
        lines.append(f"{KAFKA}kafka-acls.sh {ADMIN} --add {user} --operation Read --operation Write "
                     f"--operation Describe --operation DescribeConfigs --topic {prefix} "
                     "--resource-pattern-type prefixed")
    for group in spec.get("groups", []):
        lines.append(f"{KAFKA}kafka-acls.sh {ADMIN} --add {user} --operation Read --group {group} "
                     "--resource-pattern-type prefixed")
    return lines


def connect_access():
    return {"user": "connect", "topics": CONNECT_TOPICS, "internal_prefix": ["connect."], "groups": ["connect-cluster"]}


def reader_access():
    return [{"user": name, "secret": f"{name.upper()}_KAFKA_PASSWORD", "read_topics": READER_TOPICS,
             "groups": [f"{name}."]} for name in READERS]


def kafka_user(sh, env, compose, user, secret, project=None):
    """Create or update a SCRAM user; the password travels on standard input. The broker repeats a
    rejected setting, password included, so its message is not passed on."""
    script = ("cat > /tmp/scram && "
              f"{KAFKA}kafka-configs.sh {ADMIN} --alter --add-config-file /tmp/scram --entity-type users "
              f"--entity-name {user} >/dev/null 2>&1; status=$?; rm -f /tmp/scram; exit $status")
    try:
        compose(sh, env, "exec", "-T", "kafka", "sh", "-c", script,
                input=f"SCRAM-SHA-512=password={env[secret]}\n", project=project)
    except Exception:
        raise PlatformError(f"the broker refused the credential of the Kafka user {user}") from None


def provision_kafka(sh, env, compose, specs, project=None):
    """Users, topics and access rules of every Kafka identity; `specs` also have "secret"."""
    lines = ["set -e"]
    for spec in [{**connect_access(), "secret": "CONNECT_KAFKA_PASSWORD"}, *reader_access(), *specs]:
        kafka_user(sh, env, compose, spec["user"], spec["secret"], project=project)
        lines += kafka_access(spec)
    compose(sh, env, "exec", "-T", "kafka", "sh", "-s", input="\n".join(lines) + "\n", project=project)


BAO_ENVIRONMENT = "export BAO_ADDR=https://127.0.0.1:8200 BAO_CACERT=/openbao/config/ca.pem HOME=/tmp"


def shell_safe(secret):
    """Secrets are generated as URL-safe or Base64 text, which needs no quoting."""
    if not SAFE.fullmatch(secret):
        raise PlatformError("refusing to use a secret with unexpected characters in a shell script")
    return secret


def bao_script(env, specs):
    """The shell script that configures OpenBao's keys, policies and roles; `specs` have "role",
    "secret" (the secret ID), "keys" (name to type) and "policy" (HCL)."""
    lines = ["set -e", BAO_ENVIRONMENT,
             "export BAO_TOKEN=$(bao write -field=token auth/approle/login role_id=provisioner secret_id=- <<'EOF'",
             env["BAO_PROVISIONER_SECRET_ID"], "EOF", ")",
             "bao read sys/mounts/transit >/dev/null 2>&1 || bao secrets enable transit >/dev/null"]
    for spec in specs:
        for key, kind in spec["keys"].items():
            lines.append(f"bao read transit/keys/{key} >/dev/null 2>&1 || bao write -f transit/keys/{key} "
                         f"type={kind} >/dev/null")
        role, secret = spec["role"], shell_safe(env[spec["secret"]])
        lines += [f"bao policy write {role} - >/dev/null <<'EOF'", spec["policy"].rstrip(), "EOF",
                  f"bao write auth/approle/role/{role} token_policies={role} token_ttl=10m token_max_ttl=1h >/dev/null",
                  f"bao write auth/approle/role/{role}/role-id role_id={role} >/dev/null",
                  # printf is a shell builtin, so the value reaches no command line; no newline, which
                  # login would trim. Registering the same ID a second time is refused, which is as good.
                  f"out=$(printf %s '{secret}' | bao write auth/approle/role/{role}/custom-secret-id secret_id=- 2>&1)"
                  " || printf '%s' \"$out\" | grep -q 'already registered' || "
                  "{ printf '%s\\n' \"$out\" >&2; exit 1; }"]
    return "\n".join(lines) + "\n"


def provision_bao(sh, env, compose, specs, project=None):
    compose(sh, env, "exec", "-T", "bao", "sh", "-s", input=bao_script(env, specs), project=project)


def client_script(spec, client_id, scope_ids):
    """The kcadm commands that give the client its audiences: one optional scope each, so that a
    token is made for one audience at a time."""
    return "".join(f"/opt/keycloak/bin/kcadm.sh update clients/{client_id}/optional-client-scopes/"
                   f"{scope_ids['aud-' + audience]} -r {spec['realm']} --config /tmp/kcadm.config\n"
                   for audience in spec["audiences"])


# The staff sign-in (PRD-004 FR-013, SAD-004): an existing Keycloak session is never enough for a
# client that asks for a new authentication; level 1 is the password, level 2 the second factor.
SIGN_IN_FLOW = "staff-browser"
SIGN_IN_FLOW_STEPS = [
    # (parent flow, sub-flow or authenticator, is a sub-flow, requirement, configuration)
    (SIGN_IN_FLOW, "auth-cookie", False, "ALTERNATIVE", None),
    (SIGN_IN_FLOW, "staff-forms", True, "ALTERNATIVE", None),
    ("staff-forms", "staff-password", True, "CONDITIONAL", None),
    ("staff-password", "conditional-level-of-authentication", False, "REQUIRED",
     {"loa-condition-level": "1", "loa-max-age": "0"}),
    ("staff-password", "auth-username-password-form", False, "REQUIRED", None),
    ("staff-forms", "staff-second-factor", True, "CONDITIONAL", None),
    ("staff-second-factor", "conditional-level-of-authentication", False, "REQUIRED",
     {"loa-condition-level": "2", "loa-max-age": "0"}),
    ("staff-second-factor", "auth-otp-form", False, "REQUIRED", None),
]
# The client of the earlier design, without a secret; nothing signs in with it (SAD-004).
RETIRED_CLIENTS = ["review-console"]


def sign_in_flow(kcadm, realm):
    """Creates what is missing of the staff sign-in flow and returns the flow's identifier. Run
    again, it changes nothing."""
    def flow_id():
        found = json.loads(kcadm(f"get authentication/flows -r {realm}"))
        return next((flow["id"] for flow in found if flow["alias"] == SIGN_IN_FLOW), None)

    def step(parent, name):
        steps = json.loads(kcadm(f"get authentication/flows/{parent}/executions -r {realm}"))
        return next((found for found in steps if found.get("level") == 0
                     and name in (found.get("providerId"), found.get("displayName"))), None)

    if not flow_id():
        kcadm(f"create authentication/flows -r {realm} -f -", input=json.dumps(
            {"alias": SIGN_IN_FLOW, "providerId": "basic-flow", "topLevel": True, "builtIn": False}))
    for parent, name, is_flow, requirement, config in SIGN_IN_FLOW_STEPS:
        if not step(parent, name):
            kind, body = (("flow", {"alias": name, "type": "basic-flow", "provider": "registration-page-form"})
                          if is_flow else ("execution", {"provider": name}))
            kcadm(f"create authentication/flows/{parent}/executions/{kind} -r {realm} -f -", input=json.dumps(body))
        found = step(parent, name)
        if found["requirement"] != requirement:
            kcadm(f"update authentication/flows/{parent}/executions -r {realm} -f -",
                  input=json.dumps({**found, "requirement": requirement}))
        if config and not found.get("authenticationConfig"):
            kcadm(f"create authentication/executions/{found['id']}/config -r {realm} -f -",
                  input=json.dumps({"alias": f"{parent}-{name}", "config": config}))
    return flow_id()


def client_id_of(kcadm, realm, client_id):
    found = kcadm(f"get clients -r {realm} -q clientId={client_id} --fields id --format csv --noquotes").split()
    return found[0] if found else None


def sign_in_client(kcadm, spec, env):
    """The settings of a client that signs staff in: code with PKCE, a second factor unless the
    request says otherwise, and the exchange of its token for one audience at a time."""
    realm = spec["realm"]
    for retired in RETIRED_CLIENTS:
        if found := client_id_of(kcadm, realm, retired):
            kcadm(f"delete clients/{found} -r {realm}")
    # A token exchange names its audience, which must be a client; a service that has none, or
    # that is not delivered yet, gets one that can do nothing.
    for audience in spec["audiences"]:
        if not client_id_of(kcadm, realm, audience):
            kcadm(f"create clients -r {realm} -f -", input=json.dumps({
                "clientId": audience, "enabled": True, "publicClient": False, "standardFlowEnabled": False,
                "serviceAccountsEnabled": False, "directAccessGrantsEnabled": False}))
    return {"serviceAccountsEnabled": False, "standardFlowEnabled": True,
            "redirectUris": [env.get(spec["signIn"]["variable"]) or spec["signIn"]["redirect"]],
            "authenticationFlowBindingOverrides": {"browser": sign_in_flow(kcadm, realm)},
            "attributes": {"pkce.code.challenge.method": "S256",
                           "acr.loa.map": json.dumps({"1": "1", "2": "2"}),
                           "default.acr.values": "2",
                           "standard.token.exchange.enabled": "true"}}


def realm_roles(kcadm, realm):
    """Creates the roles of the realm file that a running realm does not have: a realm that was
    imported before is not imported again."""
    declared = json.loads((LOCAL / "keycloak/realm.json").read_text(encoding="utf-8"))
    if declared["realm"] != realm:
        return
    present = set(kcadm(f"get roles -r {realm} --fields name --format csv --noquotes").split())
    for role in declared["roles"]["realm"]:
        if role["name"] not in present:
            kcadm(f"create roles -r {realm} -f -", input=json.dumps(role))


def provision_clients(sh, env, compose, specs, project=None):
    """The Keycloak clients with which services call each other: client credentials with one
    optional scope for each audience. A spec has "realm", "client", "secret" (the name of the
    environment value) and "audiences". A spec with "signIn" ({"redirect": where the browser
    returns to, "variable": the environment value that replaces it}) is instead a client that
    signs staff in and calls in their name. Run
    again, it updates the clients: a realm that was imported before is not imported again. The
    client secret travels on standard input."""
    if not specs:
        return

    def keycloak(script, input=None):
        return compose(sh, env, "exec", "-T", "keycloak", "bash", "-c", script, input=input,
                       project=project).stdout

    def kcadm(arguments, input=None):
        return keycloak(f"/opt/keycloak/bin/kcadm.sh {arguments} --config /tmp/kcadm.config", input)

    def ids(listing):
        return dict(reversed(line.split(",", 1)) for line in listing.split() if "," in line)

    # Keycloak serves TLS only, with a certificate of the stack's own authority.
    keycloak("rm -f /tmp/provision.p12 && keytool -importcert -noprompt -alias authority -file /certs/ca.pem "
             "-keystore /tmp/provision.p12 -storetype PKCS12 -storepass changeit >/dev/null 2>&1")
    kcadm("config truststore --trustpass changeit /tmp/provision.p12")
    keycloak('KC_CLI_PASSWORD="$KEYCLOAK_ADMIN_PASSWORD" /opt/keycloak/bin/kcadm.sh config credentials '
             "--server https://localhost:8443 --realm master --user admin --config /tmp/kcadm.config")
    for realm in sorted({spec["realm"] for spec in specs}):
        realm_roles(kcadm, realm)
    for spec in specs:
        realm = spec["realm"]
        scopes = ids(kcadm(f"get client-scopes -r {realm} --fields id,name --format csv --noquotes"))
        for audience in spec["audiences"]:
            if f"aud-{audience}" not in scopes:
                kcadm(f"create client-scopes -r {realm} -f -", input=json.dumps({
                    "name": f"aud-{audience}", "protocol": "openid-connect",
                    "protocolMappers": [{"name": "audience", "protocol": "openid-connect",
                                         "protocolMapper": "oidc-audience-mapper",
                                         "config": {"included.custom.audience": audience,
                                                    "access.token.claim": "true"}}]}))
        scopes = ids(kcadm(f"get client-scopes -r {realm} --fields id,name --format csv --noquotes"))
        client = {"clientId": spec["client"], "secret": env[spec["secret"]], "enabled": True, "publicClient": False,
                  "serviceAccountsEnabled": True, "standardFlowEnabled": False,
                  "directAccessGrantsEnabled": False}
        if "signIn" in spec:
            client |= sign_in_client(kcadm, spec, env)
        found = kcadm(f"get clients -r {realm} -q clientId={spec['client']} --fields id --format csv "
                      "--noquotes").split()
        if found:
            kcadm(f"update clients/{found[0]} -r {realm} -f -", input=json.dumps(client))
        else:
            kcadm(f"create clients -r {realm} -f -", input=json.dumps(client))
            found = kcadm(f"get clients -r {realm} -q clientId={spec['client']} --fields id --format csv "
                          "--noquotes").split()
        keycloak(client_script(spec, found[0], scopes))


def connector_config(service, database):
    """The Debezium connector of a service's outbox (DEC-019 Q3, SAD-003 Relay), from the template
    that the service's integration tests also use. Secrets are named, never written; the service's own
    Kafka identity writes its topics."""
    values = {"SERVICE": service, "UPPER": service.upper().replace("-", "_"), "DB_HOST": database["container"],
              "DB_NAME": database["name"], "DB_RELAY": database["relay"]}
    template = (REPO / "deploy/local/connect/connector.json").read_text(encoding="utf-8")
    for name, value in values.items():
        template = template.replace(f"@{name}@", value)
    return json.loads(template)


def register_connector(sh, env, compose, name, config, project=None):
    """Create or update a connector through the control interface, which listens inside the container."""
    script = ("body=$(cat); length=$(printf %s \"$body\" | wc -c); exec 3<>/dev/tcp/127.0.0.1/8083; "
              "printf 'PUT /connectors/%s/config HTTP/1.1\\r\\nHost: localhost\\r\\n"
              "Content-Type: application/json\\r\\nContent-Length: %s\\r\\nConnection: close\\r\\n\\r\\n%s' "
              f"'{name}' \"$length\" \"$body\" >&3; head -n 1 <&3")
    status = compose(sh, env, "exec", "-T", "connect", "bash", "-c", script, input=json.dumps(config),
                     project=project).stdout.strip()
    if " 200 " not in status + " " and " 201 " not in status + " ":
        raise PlatformError(f"registering connector {name} answered {status!r}")


def provision(sh, env, compose, kafka=(), bao=(), services=(), clients=(), project=None, say=print, stores=(),
              stateless=()):
    """Start and configure the platform. `env` holds the platform secrets, the certificate authority
    and the image variables; `kafka` and `bao` are the specs of the services (see provision_kafka
    and provision_bao), `services` names those that need certificates of their own and of their
    database, `stateless` those without a database, and `stores` the object stores that serve TLS."""
    named = project or "kbi-local"
    volumes = platform_volumes(env) | telemetry_volumes(env)
    for name in services:
        volumes.update(service_volumes(env, name))
    for name in stateless:
        volumes.update(server_volume(env, name))
    for name in stores:
        volumes.update(store_volume(env, name))
    for volume, files in volumes.items():
        compose(sh, env, "create", "--no-recreate", volume_user(volume), project=project)
        write_volume(sh, f"{named}_{volume}", files)
    say("- platform: certificates and configuration written")
    compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", "--force-recreate", *SERVERS, project=project)
    provision_kafka(sh, env, compose, list(kafka), project=project)
    provision_bao(sh, env, compose, list(bao), project=project)
    provision_clients(sh, env, compose, list(clients), project=project)
    compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", "--force-recreate", "connect", project=project)
    say("- platform: Kafka access rules, key service and Connect ready")


def volume_user(volume):
    """The container that mounts a volume; creating it first creates the volume with Compose's labels."""
    platform = {"kafka-certs": "kafka", "keycloak-certs": "keycloak", "keycloak-import": "keycloak",
                "keycloak-db-certs": "keycloak-db", "bao-config": "bao", "connect-config": "connect",
                "simulator-certs": "simulator", "test-client-certs": "test-client",
                "jaeger-certs": "jaeger", "prometheus-certs": "prometheus"}
    if volume in platform:
        return platform[volume]
    # A service's certificates, or its database's.
    return volume.removesuffix("-certs")
