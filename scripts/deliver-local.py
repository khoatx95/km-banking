#!/usr/bin/env python3
"""Deliver a service to the local deployment (DEC-013 K24 Q3, Q4): build once, check, sign, deploy by
digest, and roll back when the new version is unhealthy.

Usage: python3 scripts/deliver-local.py <service>

1. Refuses to run with uncommitted changes: a release is built from a commit.
2. Computes the next version from the service's commits (scripts/release_version.py); stops when
   nothing since the last release is releasable.
3. Starts the local registry (deploy/local/compose.yaml), then builds the image once, pushes it and
   from then on uses only its digest.
4. Checks that digest: structure test and vulnerability gate (scripts/check-image.py).
5. Signs it with Cosign and attests its SBOM and its SLSA build provenance, then verifies all three
   with the public key. Nothing goes to a public transparency log; the provenance reaches SLSA
   Build Level 1, because this machine both builds and signs.
6. Runs the end-to-end tests against the digest in a throwaway stack (scripts/test-deployed.py),
   then the release deployed now against the schema the digest migrated (DEC-013 K32 Q2). Then creates
   or updates the database's runtime role and backs the database up (pg_dump, the last 5 kept in a
   volume; a service with "expireAfterDays" keeps them by age instead) and restores that backup in a
   restore drill (scripts/restore-drill.py). Then deploys the
   digest with Docker Compose, waits for the health check and runs smoke tests. On failure it redeploys the previous digest and keeps the data, which the previous
   release was shown to handle (DEC-013 K32 Q3), and exits 1; the backup stays for a manual restore.
   A service with object storage gets its bucket, its objects are backed up with the
   database (scripts/object_storage.py) and the restore drill restores both.
7. Records the deployed and previous digest in deploy/local/.state/, copies the command line of a
   service that has one to deploy/local/.state/releases/ and tags the commit
   `<service>-v<version>` in the local Git repository with an annotated tag that carries the
   release notes (scripts/changelog.py, DEC-013 K27); it pushes nothing.
8. Schedules the daily backup of a service whose backups expire (PRD-003 FR-025).

Warning mode (DEC-012): while config/verification/mode.json says "warn", a failed image check,
failed end-to-end tests, a failed restore drill or a failed signature check is reported as a
warning and delivery goes on. A deployment that is not healthy is still rolled back: that keeps
the running service, it does not judge the change.

Secrets (database password, keys, the first administrator) and the signing key are created on the
first run and kept only in the macOS Keychain under `kbi-local/<NAME>`. They reach Docker Compose
as environment variables of its process, never as files or command-line arguments.
"""
import base64
import io
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import re
import secrets as random
import ssl
import subprocess
import sys
import tarfile
import tempfile
import urllib.error
import urllib.request
import uuid

import changelog
import object_storage
import platform_local
import release_version
import verification_mode as verification

REPO = Path(__file__).resolve().parents[1]
COMPOSE = REPO / "deploy/local/compose.yaml"
OVERRIDE = "KBI_COMPOSE_OVERRIDE"  # names a Compose file to add; only the test stack sets it
STATE = REPO / "deploy/local/.state"
REGISTRY = "localhost:5005"
KEYCHAIN = "kbi-local/"
COSIGN_FLAGS = ["--use-signing-config=false", "--tlog-upload=false", "--allow-http-registry", "--yes"]
VERIFY_FLAGS = ["--insecure-ignore-tlog=true", "--allow-http-registry"]
BUILDER = "https://kbi.local/builders/developer-machine"
SAFE = re.compile(r"^[A-Za-z0-9+/=_.-]+$")

# What each deployable service needs, by service name. Each entry:
#   "image":    the Compose variable that holds the deployed digest, for example "ORDERS_IMAGE";
#   "secrets":  generated once and kept in the Keychain: "password", "rsa" (RSA 3072 private key,
#               PKCS#8 Base64 body), "ec" (P-256 private key, PKCS#8 Base64 body) or "aes256" (32 random
#               bytes in Base64);
#   "optional": read from the Keychain when present, never generated;
#   "settings": fixed values;
#   "public":   variables that get the Base64 public key of one of the secrets ("rsa" or "ec");
#   "socket":   the service mounts the engine's socket: delivery passes DOCKER_SOCKET_GID, its group;
#   "sbom":     the SBOM's path in the image, for example "/app/META-INF/sbom/application.cdx.json";
#   "health" and "smoke": URLs that must answer 200 after the deployment; a "smoke" entry may be
#               {"url", "status"} to expect another status, and a service whose health port is not
#               published has no "health": `compose --wait` waits for its health check;
#   "database": "container", "name", "owner", "ownerSecret", "runtime", "runtimeSecret" (owner for
#               Flyway, data-only runtime role for the service, DEC-013 K26 Q1), "backups" (the volume,
#               DEC-013 K26 Q2) and "network" (the internal network that only the service and its
#               database join, DEC-013 K9), all as declared in deploy/local/compose.yaml;
#   "files":    optional volume of files that the service writes once, beside its database; each backup
#               copies the new ones into the backups volume;
#   "objects":  optional object storage: "container" and "port" of the store, "bucket",
#               "image" (the one Compose runs), "network" (only the service and its store join),
#               "tls" (the store serves TLS with certificates of the volume <container>-certs),
#               "backups" (the volume), "accessKey" and "secretKey" (names of secrets), "table" and
#               "listing" (SQL giving "<key> <SHA-256>" of every object that must be restorable);
#   "platform": optional, for a service that uses the shared platform (scripts/platform_local.py):
#               "kafka" (its identity, topics and access rules), "bao" (its role and keys, if it uses
#               the key service) and
#               "connector" (true when Kafka Connect relays its outbox). It gets the certificate volume
#               <service>-certs and, with a database, <service>-db-certs; its database lists "relay",
#               the role of the connector, and "roles", further roles its migrations grant to. A
#               service that only needs certificates has no "kafka";
#   "test":     settings of its throwaway test stack (scripts/test-deployed.py).
# A service without a database has no "database" entry: nothing is backed up or drilled for it.
# Add one entry per deployable service, keyed by its directory name, with the fields described above
# and its containers in deploy/local/compose.yaml.

# The services that write audit events (SAD-003 Contracts).
AUDIT_SOURCES = ("onboarding", "application", "identity", "document", "ekyc", "screening", "risk", "review",
                 "provisioning", "notification", "integration")
AUDIT_CONSUMED = ([f"{source}.audit-recorded.v1" for source in AUDIT_SOURCES]
                  + [f"{source}.audit-checkpointed.v1" for source in AUDIT_SOURCES]
                  + ["onboarding.status-changed.v1", "provisioning.account-closed.v1"])
# Its dead letters carry the consumer's name (SAD-003 Contracts).
AUDIT_DEAD_LETTERS = ["audit." + topic.replace(".", "-", 1) + ".dlt" for topic in AUDIT_CONSUMED]
# The events application consumes (SAD-001 Contracts) and its dead letters.
APPLICATION_CONSUMED = ["onboarding.status-changed.v1", "provisioning.account-closed.v1",
                        "audit.legal-hold-changed.v1"]
APPLICATION_DEAD_LETTERS = ["application." + topic.replace(".", "-", 1) + ".dlt" for topic in APPLICATION_CONSUMED]
# The events integration consumes (SAD-002 Contracts) and its dead letters.
INTEGRATION_CONSUMED = list(APPLICATION_CONSUMED)
INTEGRATION_DEAD_LETTERS = ["integration." + topic.replace(".", "-", 1) + ".dlt" for topic in INTEGRATION_CONSUMED]
INTEGRATION_CALLERS = ["ekyc", "screening", "identity", "notification", "provisioning", "document"]
# The events onboarding consumes (SAD-001 Contracts), its commands and its dead letters.
ONBOARDING_CONSUMED = ["ekyc.check-completed.v1", "identity.phone-owner-checked.v1", "screening.check-completed.v1",
                       "risk.decision-made.v1", "review.case-decided.v1", "document.terms-signed.v1",
                       "provisioning.account-created.v1", "provisioning.attempts-exhausted.v1",
                       "identity.credential-disabled.v1", "document.terms-voided.v1",
                       "provisioning.account-closed.v1", "audit.legal-hold-changed.v1"]
ONBOARDING_DEAD_LETTERS = ["onboarding." + topic.replace(".", "-", 1) + ".dlt" for topic in ONBOARDING_CONSUMED]
ONBOARDING_COMMANDS = ["onboarding." + command + "-requested.v1" for command in (
    "ekyc", "phone-owner", "screening", "decision", "review", "signing", "provisioning", "credential-disable",
    "closure", "terms-void")]
# The events identity consumes (SAD-001 Contracts): the commands and status of onboarding.
IDENTITY_CONSUMED = ["onboarding.phone-owner-requested.v1", "onboarding.credential-disable-requested.v1",
                     "onboarding.status-changed.v1", "provisioning.account-closed.v1", "audit.legal-hold-changed.v1"]
IDENTITY_DEAD_LETTERS = ["identity." + topic.replace(".", "-", 1) + ".dlt" for topic in IDENTITY_CONSUMED]
# The events screening consumes (SAD-001 Contracts): the command and status of onboarding.
SCREENING_CONSUMED = ["onboarding.screening-requested.v1", "onboarding.status-changed.v1",
                      "provisioning.account-closed.v1", "audit.legal-hold-changed.v1"]
SCREENING_DEAD_LETTERS = ["screening." + topic.replace(".", "-", 1) + ".dlt" for topic in SCREENING_CONSUMED]
# The events ekyc consumes (SAD-001 Contracts): the command and status of onboarding.
EKYC_CONSUMED = ["onboarding.ekyc-requested.v1", "onboarding.status-changed.v1",
                 "provisioning.account-closed.v1", "audit.legal-hold-changed.v1"]
EKYC_DEAD_LETTERS = ["ekyc." + topic.replace(".", "-", 1) + ".dlt" for topic in EKYC_CONSUMED]
# The events risk consumes (SAD-001 Contracts): the command and status of onboarding.
RISK_CONSUMED = ["onboarding.decision-requested.v1", "onboarding.status-changed.v1",
                 "provisioning.account-closed.v1", "audit.legal-hold-changed.v1"]
RISK_DEAD_LETTERS = ["risk." + topic.replace(".", "-", 1) + ".dlt" for topic in RISK_CONSUMED]
# The events review consumes (SAD-001 Contracts): the command and status of onboarding.
REVIEW_CONSUMED = ["onboarding.review-requested.v1", "onboarding.status-changed.v1",
                   "provisioning.account-closed.v1", "audit.legal-hold-changed.v1"]
REVIEW_DEAD_LETTERS = ["review." + topic.replace(".", "-", 1) + ".dlt" for topic in REVIEW_CONSUMED]
# The events provisioning consumes (SAD-001 Contracts, DEC-033): the commands and status of
# onboarding, and what risk, review and document publish about an application.
PROVISIONING_CONSUMED = ["onboarding.provisioning-requested.v1", "onboarding.closure-requested.v1",
                         "onboarding.status-changed.v1", "risk.decision-made.v1", "review.case-decided.v1",
                         "document.terms-signed.v1", "document.terms-voided.v1", "audit.legal-hold-changed.v1"]
PROVISIONING_DEAD_LETTERS = ["provisioning." + topic.replace(".", "-", 1) + ".dlt" for topic in PROVISIONING_CONSUMED]
# The events notification consumes (SAD-001 Contracts): the statuses of onboarding and the lifecycle.
NOTIFICATION_CONSUMED = ["onboarding.status-changed.v1", "provisioning.account-closed.v1",
                         "audit.legal-hold-changed.v1"]
NOTIFICATION_DEAD_LETTERS = ["notification." + topic.replace(".", "-", 1) + ".dlt" for topic in NOTIFICATION_CONSUMED]
# The events document consumes (SAD-001 Contracts) and its dead letters.
DOCUMENT_CONSUMED = ["onboarding.signing-requested.v1", "onboarding.terms-void-requested.v1",
                     "integration.e-signature-completed.v1", "onboarding.status-changed.v1",
                     "provisioning.account-closed.v1", "audit.legal-hold-changed.v1"]
DOCUMENT_DEAD_LETTERS = ["document." + topic.replace(".", "-", 1) + ".dlt" for topic in DOCUMENT_CONSUMED]
DOCUMENT_KEY_POLICY = ('path "transit/datakey/plaintext/document-data" { capabilities = ["update"] }\n'
                       'path "transit/decrypt/document-data" { capabilities = ["update"] }\n')
AUDIT_SIGNING_POLICY = ('path "transit/sign/audit-signing" { capabilities = ["update"] }\n'
                        'path "transit/verify/audit-signing" { capabilities = ["update"] }\n')

SERVICES = {
    # The way in from outside (SAD-004). It has no database, broker or client; its health port is not
    # published, and a path outside its two routes is refused over TLS.
    "gateway": {
        "image": "GATEWAY_IMAGE",
        "secrets": {},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "smoke": [{"url": "https://127.0.0.1:18300/", "status": 404}],
        "platform": {"connector": False},
        "test": {
            "port": "28300",
            "scheme": "https",
            # The network on which the scan reaches the service.
            "network": "edge",
            # bff and console do not run in this stack, so a route answers 503, which the fuzzer would
            # report.
            "excluded": ["--exclude-checks", "not_a_server_error"],
        },
    },
    # The API of the app (SAD-004). It has no database or broker; it publishes no port, so only its
    # own health check says that it is ready. Its Keycloak client serves the steps before a step token.
    "bff": {
        "image": "BFF_IMAGE",
        "secrets": {"BFF_CLIENT_SECRET": "password"},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "smoke": [],
        "platform": {
            "keycloak": {"realm": "kbi", "client": "bff", "secret": "BFF_CLIENT_SECRET",
                         "audiences": ["onboarding", "identity"]},
            "connector": False,
        },
        "test": {
            "port": "28301",
            "scheme": "https",
            # The local stack publishes no port of it; its throwaway test stack does, so that the
            # suites reach it (SAD-004 Ports of the core services).
            "publish": True,
            # No owner of a step runs in its test stack, so a relayed step answers 503, which the
            # fuzzer would report.
            "excluded": ["--exclude-checks", "not_a_server_error"],
        },
    },
    "console": {
        "image": "CONSOLE_IMAGE",
        "secrets": {**{name: "password" for name in (
            "CONSOLE_DB_PASSWORD", "CONSOLE_DB_RUNTIME_PASSWORD", "CONSOLE_CLIENT_SECRET")},
            "CONSOLE_SESSION_KEY": "aes256"},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "smoke": [],
        "database": {"container": "console-db", "name": "console", "owner": "console",
                     "ownerSecret": "CONSOLE_DB_PASSWORD", "runtime": "console_app",
                     "runtimeSecret": "CONSOLE_DB_RUNTIME_PASSWORD", "backups": "console-db-backups",
                     "network": "console-data"},
        "expireAfterDays": 35,
        "platform": {
            # Signs staff in and calls in their name: a token for one of these at a time (SAD-004).
            "keycloak": {"realm": "kbi", "client": "console", "secret": "CONSOLE_CLIENT_SECRET",
                         "audiences": ["review", "onboarding", "audit", "screening"],
                         "signIn": {"redirect": "https://127.0.0.1:18300/console/callback",
                                    "variable": "CONSOLE_REDIRECT_URL"}},
            "connector": False,
        },
        "test": {
            "port": "28302",
            "scheme": "https",
            # The local stack publishes no port of it: the gateway does.
            "publish": True,
            # The pages call these with a token that Keycloak exchanged for the person.
            "dependencies": ["review", "audit", "screening"],
            "env": {"CONSOLE_REDIRECT_URL": "https://127.0.0.1:28302/console/callback"},
            # People of the test stack only, each with a password and a second factor.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "console", "clients": {},
                         "staff": {"e2e-reviewer": ["reviewer"], "e2e-auditor": ["auditor"],
                                   "e2e-compliance": ["compliance"], "e2e-compliance-two": ["compliance"]}},
            "checks": [{"name": "the schema was migrated",
                        "sql": "select exists (select 1 from flyway_schema_history where success)"}],
        },
    },
    "audit": {
        "image": "AUDIT_IMAGE",
        "secrets": {name: "password" for name in (
            "AUDIT_DB_PASSWORD", "AUDIT_DB_RUNTIME_PASSWORD", "AUDIT_DB_RETENTION_PASSWORD",
            "AUDIT_DB_RELAY_PASSWORD", "AUDIT_KAFKA_PASSWORD", "AUDIT_KEY_SERVICE_SECRET_ID")},
        "settings": {"AUDIT_FEATURES_SEARCH_ENABLED": "true"},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18201/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18201/actuator/health/liveness"],
        "database": {"container": "audit-db", "name": "audit", "owner": "audit", "ownerSecret": "AUDIT_DB_PASSWORD",
                     "runtime": "audit_app", "runtimeSecret": "AUDIT_DB_RUNTIME_PASSWORD", "relay": "audit_relay",
                     "roles": {"audit_retention": {"secret": "AUDIT_DB_RETENTION_PASSWORD"},
                               "audit_relay": {"secret": "AUDIT_DB_RELAY_PASSWORD", "replication": True}},
                     "backups": "audit-db-backups", "network": "audit-data"},
        # The signature of each day (SAD-003 Signatures).
        "files": "audit-signatures",
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        # The restore drill checks the hash chain of the restored copy with the service's own code (AC-017).
        "restoreCheck": {"main": "com.kbi.audit.bootstrap.RestoreCheckApplication",
                         "urlVariable": "AUDIT_DB_URL",
                         "url": "jdbc:postgresql://audit-db:5432/{database}?sslmode=verify-full&sslrootcert=/certs/ca.pem",
                         "environment": {"AUDIT_SIGNATURE_DIRECTORY": "/backups/files"}},
        "platform": {
            "kafka": {"user": "audit", "secret": "AUDIT_KAFKA_PASSWORD", "write_prefixes": ["audit."],
                      "read_topics": AUDIT_CONSUMED + AUDIT_DEAD_LETTERS, "groups": ["audit"],
                      "topics": [(name, 3) for name in ["audit.legal-hold-changed.v1", "audit.heartbeat.audit",
                                                        *AUDIT_DEAD_LETTERS]]},
            "bao": {"role": "audit", "secret": "AUDIT_KEY_SERVICE_SECRET_ID", "keys": {"audit-signing": "ed25519"},
                    "policy": AUDIT_SIGNING_POLICY},
            "connector": True,
        },
        "test": {
            "port": "28201",
            "scheme": "https",
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "audit",
                         "clients": {"e2e-auditor": ["auditor"], "e2e-compliance": ["compliance"],
                                     "e2e-compliance-two": ["compliance"], "e2e-operator": ["operator"]},
                         "fuzzers": ["e2e-auditor", "e2e-compliance", "e2e-operator"]},
            # A second identity of the test stack only: it writes as a source service and reads what
            # the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "AUDIT_E2E_KAFKA_PASSWORD", "write_prefixes": ["onboarding."],
                       "read_topics": ["audit.legal-hold-changed.v1"], "groups": ["e2e"],
                       "topics": [("onboarding.audit-recorded.v1", 3)]}],
            # The daily jobs run every few seconds there, so that signing and verification through the
            # key service happen during the tests.
            "env": {"AUDIT_JOBS_SIGN_CRON": "*/5 * * * * *", "AUDIT_JOBS_VERIFY_CRON": "*/10 * * * * *"},
            "checks": [{"name": "the chain was verified",
                        "sql": "select exists (select 1 from audit_entry where action_code = 'chain-verified' "
                               "and outcome = 'PASSED')"}],
            "files": ["/var/lib/audit/signatures"],
        },
    },
    "identity": {
        "image": "IDENTITY_IMAGE",
        "secrets": {**{name: "password" for name in (
            "IDENTITY_DB_PASSWORD", "IDENTITY_DB_RUNTIME_PASSWORD", "IDENTITY_DB_RELAY_PASSWORD",
            "IDENTITY_KAFKA_PASSWORD", "IDENTITY_CLIENT_SECRET")},
            "IDENTITY_HASH_KEY": "aes256", "IDENTITY_COLUMN_KEY": "aes256", "IDENTITY_STEP_PRIVATE_KEY": "ec"},
        "public": {"IDENTITY_STEP_PUBLIC_KEY": "IDENTITY_STEP_PRIVATE_KEY"},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18205/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18205/actuator/health/liveness"],
        "database": {"container": "identity-db", "name": "identity", "owner": "identity",
                     "ownerSecret": "IDENTITY_DB_PASSWORD", "runtime": "identity_app",
                     "runtimeSecret": "IDENTITY_DB_RUNTIME_PASSWORD", "relay": "identity_relay",
                     "roles": {"identity_relay": {"secret": "IDENTITY_DB_RELAY_PASSWORD", "replication": True}},
                     "backups": "identity-db-backups", "network": "identity-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "identity", "secret": "IDENTITY_KAFKA_PASSWORD",
                      "write_prefixes": ["identity."],
                      "read_topics": IDENTITY_CONSUMED + IDENTITY_DEAD_LETTERS, "groups": ["identity"],
                      "topics": [(name, 3) for name in [
                          "identity.phone-owner-checked.v1", "identity.credential-disabled.v1",
                          "identity.audit-recorded.v1", "identity.audit-checkpointed.v1",
                          "identity.heartbeat.identity", *IDENTITY_DEAD_LETTERS]]},
            # Its calls to application and integration: one token for each of them.
            "keycloak": {"realm": "kbi", "client": "identity", "secret": "IDENTITY_CLIENT_SECRET",
                         "audiences": ["application", "integration"]},
            "connector": True,
        },
        "test": {
            "port": "28205",
            "scheme": "https",
            # The callers carry the client names that the operations allow.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "identity",
                         "clients": {"onboarding": [], "bff": [], "e2e-operator": ["operator"]},
                         "fuzzers": ["onboarding", "bff", "e2e-operator"]},
            # A second identity of the test stack only: it reads what the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "IDENTITY_E2E_KAFKA_PASSWORD", "write_prefixes": [],
                       "read_topics": ["identity.audit-recorded.v1"], "groups": ["e2e"]}],
            "checks": [{"name": "the verification was stored",
                        "sql": "select exists (select 1 from phone_verification)"}],
        },
    },
    "screening": {
        "image": "SCREENING_IMAGE",
        "secrets": {**{name: "password" for name in (
            "SCREENING_DB_PASSWORD", "SCREENING_DB_RUNTIME_PASSWORD", "SCREENING_DB_RELAY_PASSWORD",
            "SCREENING_KAFKA_PASSWORD", "SCREENING_CLIENT_SECRET")},
            "SCREENING_HASH_KEY": "aes256"},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18206/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18206/actuator/health/liveness"],
        "database": {"container": "screening-db", "name": "screening", "owner": "screening",
                     "ownerSecret": "SCREENING_DB_PASSWORD", "runtime": "screening_app",
                     "runtimeSecret": "SCREENING_DB_RUNTIME_PASSWORD", "relay": "screening_relay",
                     "roles": {"screening_relay": {"secret": "SCREENING_DB_RELAY_PASSWORD", "replication": True}},
                     "backups": "screening-db-backups", "network": "screening-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "screening", "secret": "SCREENING_KAFKA_PASSWORD",
                      "write_prefixes": ["screening."],
                      "read_topics": SCREENING_CONSUMED + SCREENING_DEAD_LETTERS, "groups": ["screening"],
                      "topics": [(name, 3) for name in [
                          "screening.check-completed.v1",
                          "screening.audit-recorded.v1", "screening.audit-checkpointed.v1",
                          "screening.heartbeat.screening", *SCREENING_DEAD_LETTERS]]},
            # Its calls to application and integration: one token for each of them.
            "keycloak": {"realm": "kbi", "client": "screening", "secret": "SCREENING_CLIENT_SECRET",
                         "audiences": ["application", "integration"]},
            "connector": True,
        },
        "test": {
            "port": "28206",
            "scheme": "https",
            # The callers carry the client names that the operations allow.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "screening",
                         "clients": {"risk": [], "e2e-compliance": ["compliance"],
                                     "e2e-compliance-two": ["compliance"], "e2e-operator": ["operator"]},
                         "fuzzers": ["risk", "e2e-compliance", "e2e-operator"]},
            # A second screening of the test stack only: it reads what the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "SCREENING_E2E_KAFKA_PASSWORD", "write_prefixes": [],
                       "read_topics": ["screening.audit-recorded.v1"], "groups": ["e2e"]}],
            "checks": [{"name": "the approved blocklist was stored",
                        "sql": "select exists (select 1 from blocklist_import where approved_by is not null)"}],
        },
    },
    "ekyc": {
        "image": "EKYC_IMAGE",
        "secrets": {name: "password" for name in (
            "EKYC_DB_PASSWORD", "EKYC_DB_RUNTIME_PASSWORD", "EKYC_DB_RELAY_PASSWORD",
            "EKYC_KAFKA_PASSWORD", "EKYC_CLIENT_SECRET")},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18208/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18208/actuator/health/liveness"],
        "database": {"container": "ekyc-db", "name": "ekyc", "owner": "ekyc",
                     "ownerSecret": "EKYC_DB_PASSWORD", "runtime": "ekyc_app",
                     "runtimeSecret": "EKYC_DB_RUNTIME_PASSWORD", "relay": "ekyc_relay",
                     "roles": {"ekyc_relay": {"secret": "EKYC_DB_RELAY_PASSWORD", "replication": True}},
                     "backups": "ekyc-db-backups", "network": "ekyc-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "ekyc", "secret": "EKYC_KAFKA_PASSWORD",
                      "write_prefixes": ["ekyc."],
                      "read_topics": EKYC_CONSUMED + EKYC_DEAD_LETTERS, "groups": ["ekyc"],
                      "topics": [(name, 3) for name in [
                          "ekyc.check-completed.v1",
                          "ekyc.audit-recorded.v1", "ekyc.audit-checkpointed.v1",
                          "ekyc.heartbeat.ekyc", *EKYC_DEAD_LETTERS]]},
            # Its calls to application, document and integration: one token for each of them.
            "keycloak": {"realm": "kbi", "client": "ekyc", "secret": "EKYC_CLIENT_SECRET",
                         "audiences": ["application", "document", "integration"]},
            "connector": True,
        },
        "test": {
            "port": "28208",
            "scheme": "https",
            # The callers carry the client names that the operations allow.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "ekyc",
                         "clients": {"risk": [], "review": [], "e2e-operator": ["operator"]},
                         "fuzzers": ["risk", "e2e-operator"]},
            # A second identity of the test stack only: it reads what the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "EKYC_E2E_KAFKA_PASSWORD", "write_prefixes": [],
                       "read_topics": ["ekyc.audit-recorded.v1"], "groups": ["e2e"]}],
            "checks": [{"name": "the policy was registered",
                        "sql": "select exists (select 1 from policy_version)"}],
        },
    },
    "risk": {
        "image": "RISK_IMAGE",
        "secrets": {name: "password" for name in (
            "RISK_DB_PASSWORD", "RISK_DB_RUNTIME_PASSWORD", "RISK_DB_RELAY_PASSWORD",
            "RISK_KAFKA_PASSWORD", "RISK_CLIENT_SECRET")},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18209/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18209/actuator/health/liveness"],
        "database": {"container": "risk-db", "name": "risk", "owner": "risk",
                     "ownerSecret": "RISK_DB_PASSWORD", "runtime": "risk_app",
                     "runtimeSecret": "RISK_DB_RUNTIME_PASSWORD", "relay": "risk_relay",
                     "roles": {"risk_relay": {"secret": "RISK_DB_RELAY_PASSWORD", "replication": True}},
                     "backups": "risk-db-backups", "network": "risk-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "risk", "secret": "RISK_KAFKA_PASSWORD",
                      "write_prefixes": ["risk."],
                      "read_topics": RISK_CONSUMED + RISK_DEAD_LETTERS, "groups": ["risk"],
                      "topics": [(name, 3) for name in [
                          "risk.decision-made.v1",
                          "risk.audit-recorded.v1", "risk.audit-checkpointed.v1",
                          "risk.heartbeat.risk", *RISK_DEAD_LETTERS]]},
            # Its calls to ekyc, screening and identity: one token for each of them.
            "keycloak": {"realm": "kbi", "client": "risk", "secret": "RISK_CLIENT_SECRET",
                         "audiences": ["ekyc", "screening", "identity"]},
            "connector": True,
        },
        "test": {
            "port": "28209",
            "scheme": "https",
            # The callers carry the client names that the operations allow.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "risk",
                         "clients": {"review": [], "e2e-operator": ["operator"]},
                         "fuzzers": ["review", "e2e-operator"]},
            # A second identity of the test stack only: it reads what the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "RISK_E2E_KAFKA_PASSWORD", "write_prefixes": [],
                       "read_topics": ["risk.audit-recorded.v1"], "groups": ["e2e"]}],
            "checks": [{"name": "the policy was registered",
                        "sql": "select exists (select 1 from policy_version)"}],
        },
    },
    "review": {
        "image": "REVIEW_IMAGE",
        "secrets": {name: "password" for name in (
            "REVIEW_DB_PASSWORD", "REVIEW_DB_RUNTIME_PASSWORD", "REVIEW_DB_RELAY_PASSWORD",
            "REVIEW_KAFKA_PASSWORD", "REVIEW_CLIENT_SECRET")},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18210/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18210/actuator/health/liveness"],
        "database": {"container": "review-db", "name": "review", "owner": "review",
                     "ownerSecret": "REVIEW_DB_PASSWORD", "runtime": "review_app",
                     "runtimeSecret": "REVIEW_DB_RUNTIME_PASSWORD", "relay": "review_relay",
                     "roles": {"review_relay": {"secret": "REVIEW_DB_RELAY_PASSWORD", "replication": True}},
                     "backups": "review-db-backups", "network": "review-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "review", "secret": "REVIEW_KAFKA_PASSWORD",
                      "write_prefixes": ["review."],
                      "read_topics": REVIEW_CONSUMED + REVIEW_DEAD_LETTERS, "groups": ["review"],
                      "topics": [(name, 3) for name in [
                          "review.case-decided.v1",
                          "review.audit-recorded.v1", "review.audit-checkpointed.v1",
                          "review.heartbeat.review", *REVIEW_DEAD_LETTERS]]},
            # Its calls to risk, ekyc, screening and document: one token for each of them.
            "keycloak": {"realm": "kbi", "client": "review", "secret": "REVIEW_CLIENT_SECRET",
                         "audiences": ["risk", "ekyc", "screening", "document"]},
            "connector": True,
        },
        "test": {
            "port": "28210",
            "scheme": "https",
            # The callers carry the roles that the operations allow.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "review",
                         "clients": {"e2e-reviewer": ["reviewer"], "e2e-operator": ["operator"]},
                         "fuzzers": ["e2e-reviewer", "e2e-operator"]},
            # A second identity of the test stack only: it reads what the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "REVIEW_E2E_KAFKA_PASSWORD", "write_prefixes": [],
                       "read_topics": ["review.audit-recorded.v1"], "groups": ["e2e"]}],
            "checks": [{"name": "the schema was migrated",
                        "sql": "select exists (select 1 from flyway_schema_history where success)"}],
        },
    },
    "provisioning": {
        "image": "PROVISIONING_IMAGE",
        "secrets": {name: "password" for name in (
            "PROVISIONING_DB_PASSWORD", "PROVISIONING_DB_RUNTIME_PASSWORD", "PROVISIONING_DB_RELAY_PASSWORD",
            "PROVISIONING_KAFKA_PASSWORD", "PROVISIONING_CLIENT_SECRET")},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18211/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18211/actuator/health/liveness"],
        "database": {"container": "provisioning-db", "name": "provisioning", "owner": "provisioning",
                     "ownerSecret": "PROVISIONING_DB_PASSWORD", "runtime": "provisioning_app",
                     "runtimeSecret": "PROVISIONING_DB_RUNTIME_PASSWORD", "relay": "provisioning_relay",
                     "roles": {"provisioning_relay": {"secret": "PROVISIONING_DB_RELAY_PASSWORD", "replication": True}},
                     "backups": "provisioning-db-backups", "network": "provisioning-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "provisioning", "secret": "PROVISIONING_KAFKA_PASSWORD",
                      "write_prefixes": ["provisioning."],
                      "read_topics": PROVISIONING_CONSUMED + PROVISIONING_DEAD_LETTERS, "groups": ["provisioning"],
                      "topics": [(name, 3) for name in [
                          "provisioning.account-created.v1", "provisioning.attempts-exhausted.v1",
                          "provisioning.account-closed.v1",
                          "provisioning.audit-recorded.v1", "provisioning.audit-checkpointed.v1",
                          "provisioning.heartbeat.provisioning", *PROVISIONING_DEAD_LETTERS]]},
            # Its calls to application and integration: one token for each of them.
            "keycloak": {"realm": "kbi", "client": "provisioning", "secret": "PROVISIONING_CLIENT_SECRET",
                         "audiences": ["application", "integration"]},
            "connector": True,
        },
        "test": {
            "port": "28211",
            "scheme": "https",
            # The callers carry the roles that the operations allow.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "provisioning",
                         "clients": {"e2e-compliance": ["compliance"], "e2e-operator": ["operator"]},
                         "fuzzers": ["e2e-operator"]},
            # A second identity of the test stack only: it reads what the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "PROVISIONING_E2E_KAFKA_PASSWORD", "write_prefixes": [],
                       "read_topics": ["provisioning.audit-recorded.v1"], "groups": ["e2e"]}],
            "checks": [{"name": "the schema was migrated",
                        "sql": "select exists (select 1 from flyway_schema_history where success)"}],
        },
    },
    "notification": {
        "image": "NOTIFICATION_IMAGE",
        "secrets": {name: "password" for name in (
            "NOTIFICATION_DB_PASSWORD", "NOTIFICATION_DB_RUNTIME_PASSWORD", "NOTIFICATION_DB_RELAY_PASSWORD",
            "NOTIFICATION_KAFKA_PASSWORD", "NOTIFICATION_CLIENT_SECRET")},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18212/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18212/actuator/health/liveness"],
        "database": {"container": "notification-db", "name": "notification", "owner": "notification",
                     "ownerSecret": "NOTIFICATION_DB_PASSWORD", "runtime": "notification_app",
                     "runtimeSecret": "NOTIFICATION_DB_RUNTIME_PASSWORD", "relay": "notification_relay",
                     "roles": {"notification_relay": {"secret": "NOTIFICATION_DB_RELAY_PASSWORD", "replication": True}},
                     "backups": "notification-db-backups", "network": "notification-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "notification", "secret": "NOTIFICATION_KAFKA_PASSWORD",
                      "write_prefixes": ["notification."],
                      "read_topics": NOTIFICATION_CONSUMED + NOTIFICATION_DEAD_LETTERS, "groups": ["notification"],
                      "topics": [(name, 3) for name in [
                          "notification.message-sent.v1",
                          "notification.audit-recorded.v1", "notification.audit-checkpointed.v1",
                          "notification.heartbeat.notification", *NOTIFICATION_DEAD_LETTERS]]},
            # Its calls to identity, application and integration: one token for each of them.
            "keycloak": {"realm": "kbi", "client": "notification", "secret": "NOTIFICATION_CLIENT_SECRET",
                         "audiences": ["identity", "application", "integration"]},
            "connector": True,
        },
        "test": {
            "port": "28212",
            "scheme": "https",
            # The callers carry the roles that the operations allow.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "notification",
                         "clients": {"e2e-compliance": ["compliance"], "e2e-operator": ["operator"]},
                         "fuzzers": ["e2e-operator"]},
            # A second identity of the test stack only: it reads what the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "NOTIFICATION_E2E_KAFKA_PASSWORD", "write_prefixes": [],
                       "read_topics": ["notification.audit-recorded.v1"], "groups": ["e2e"]}],
            "checks": [{"name": "the schema was migrated",
                        "sql": "select exists (select 1 from flyway_schema_history where success)"}],
        },
    },
    "document": {
        "image": "DOCUMENT_IMAGE",
        "secrets": {name: "password" for name in (
            "DOCUMENT_DB_PASSWORD", "DOCUMENT_DB_RUNTIME_PASSWORD", "DOCUMENT_DB_RELAY_PASSWORD",
            "DOCUMENT_KAFKA_PASSWORD", "DOCUMENT_CLIENT_SECRET", "DOCUMENT_KEY_SERVICE_SECRET_ID",
            "DOCUMENT_STORE_ACCESS_KEY", "DOCUMENT_STORE_SECRET_KEY")},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18207/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18207/actuator/health/liveness"],
        "database": {"container": "document-db", "name": "document", "owner": "document",
                     "ownerSecret": "DOCUMENT_DB_PASSWORD", "runtime": "document_app",
                     "runtimeSecret": "DOCUMENT_DB_RUNTIME_PASSWORD", "relay": "document_relay",
                     "roles": {"document_relay": {"secret": "DOCUMENT_DB_RELAY_PASSWORD", "replication": True}},
                     "backups": "document-db-backups", "network": "document-data"},
        # The files of applications, encrypted by the service before they arrive (DEC-029).
        "objects": {"container": "document-objects", "port": "8333", "bucket": "document",
                    "image": "chrislusf/seaweedfs:4.59@sha256:"
                             "99e4fa17c0e5e449e75faa67957a6216b4c342f9c5ab868474c25d5f028c3aef",
                    "network": "document-objects", "backups": "document-objects-backups", "tls": True,
                    "accessKey": "DOCUMENT_STORE_ACCESS_KEY", "secretKey": "DOCUMENT_STORE_SECRET_KEY",
                    "table": "stored_file",
                    "listing": "select object_key || ' ' || object_digest from stored_file "
                               "where object_key is not null order by 1"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "document", "secret": "DOCUMENT_KAFKA_PASSWORD",
                      "write_prefixes": ["document."],
                      "read_topics": DOCUMENT_CONSUMED + DOCUMENT_DEAD_LETTERS, "groups": ["document"],
                      "topics": [(name, 3) for name in [
                          "document.terms-signed.v1", "document.terms-voided.v1",
                          "document.audit-recorded.v1", "document.audit-checkpointed.v1",
                          "document.heartbeat.document", *DOCUMENT_DEAD_LETTERS]]},
            # Its calls to application and integration: one token for each of them.
            "keycloak": {"realm": "kbi", "client": "document", "secret": "DOCUMENT_CLIENT_SECRET",
                         "audiences": ["application", "integration"]},
            "bao": {"role": "document", "secret": "DOCUMENT_KEY_SERVICE_SECRET_ID",
                    "keys": {"document-data": "aes256-gcm96"}, "policy": DOCUMENT_KEY_POLICY},
            "connector": True,
        },
        "test": {
            "port": "28207",
            "scheme": "https",
            # The callers carry the client names that the operations allow. An upload needs a step
            # token of identity, so the deployed tests do not upload.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "document",
                         "clients": {"ekyc": [], "integration": [], "review": [], "e2e-operator": ["operator"]},
                         "fuzzers": ["ekyc", "integration", "e2e-operator"]},
            # A second identity of the test stack only: it reads what the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "DOCUMENT_E2E_KAFKA_PASSWORD", "write_prefixes": [],
                       "read_topics": ["document.audit-recorded.v1"], "groups": ["e2e"]}],
            "checks": [{"name": "the terms were registered",
                        "sql": "select exists (select 1 from policy_version)"}],
        },
    },
    "application": {
        "image": "APPLICATION_IMAGE",
        "secrets": {**{name: "password" for name in (
            "APPLICATION_DB_PASSWORD", "APPLICATION_DB_RUNTIME_PASSWORD", "APPLICATION_DB_RELAY_PASSWORD",
            "APPLICATION_KAFKA_PASSWORD")},
            "APPLICATION_DATA_KEY": "aes256", "APPLICATION_FINGERPRINT_KEY": "aes256"},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18202/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18202/actuator/health/liveness"],
        "database": {"container": "application-db", "name": "application", "owner": "application",
                     "ownerSecret": "APPLICATION_DB_PASSWORD", "runtime": "application_app",
                     "runtimeSecret": "APPLICATION_DB_RUNTIME_PASSWORD", "relay": "application_relay",
                     "roles": {"application_relay": {"secret": "APPLICATION_DB_RELAY_PASSWORD",
                                                     "replication": True}},
                     "backups": "application-db-backups", "network": "application-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "application", "secret": "APPLICATION_KAFKA_PASSWORD",
                      "write_prefixes": ["application."],
                      "read_topics": APPLICATION_CONSUMED + APPLICATION_DEAD_LETTERS, "groups": ["application"],
                      "topics": [(name, 3) for name in [
                          "application.audit-recorded.v1", "application.audit-checkpointed.v1",
                          "application.heartbeat.application", *APPLICATION_DEAD_LETTERS]]},
            "connector": True,
        },
        "test": {
            "port": "28202",
            "scheme": "https",
            # The callers carry the client names that the service's allow-lists name.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "application",
                         "clients": {"onboarding": [], "ekyc": [], "e2e-operator": ["operator"]},
                         "fuzzers": ["onboarding", "ekyc", "e2e-operator"]},
            # A second identity of the test stack only: it writes as onboarding and reads what the
            # outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "APPLICATION_E2E_KAFKA_PASSWORD", "write_prefixes": ["onboarding."],
                       "read_topics": ["application.audit-recorded.v1"], "groups": ["e2e"],
                       "topics": [("onboarding.status-changed.v1", 3)]}],
            "checks": [{"name": "the status event was processed",
                        "sql": "select exists (select 1 from inbox_event)"}],
        },
    },
    "onboarding": {
        "image": "ONBOARDING_IMAGE",
        "secrets": {name: "password" for name in (
            "ONBOARDING_DB_PASSWORD", "ONBOARDING_DB_RUNTIME_PASSWORD", "ONBOARDING_DB_RELAY_PASSWORD",
            "ONBOARDING_KAFKA_PASSWORD", "ONBOARDING_CLIENT_SECRET")},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18204/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18204/actuator/health/liveness"],
        "database": {"container": "onboarding-db", "name": "onboarding", "owner": "onboarding",
                     "ownerSecret": "ONBOARDING_DB_PASSWORD", "runtime": "onboarding_app",
                     "runtimeSecret": "ONBOARDING_DB_RUNTIME_PASSWORD", "relay": "onboarding_relay",
                     "roles": {"onboarding_relay": {"secret": "ONBOARDING_DB_RELAY_PASSWORD",
                                                    "replication": True}},
                     "backups": "onboarding-db-backups", "network": "onboarding-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "onboarding", "secret": "ONBOARDING_KAFKA_PASSWORD",
                      "write_prefixes": ["onboarding."],
                      "read_topics": ONBOARDING_CONSUMED + ONBOARDING_DEAD_LETTERS, "groups": ["onboarding"],
                      "topics": [(name, 3) for name in [
                          "onboarding.status-changed.v1", "onboarding.audit-recorded.v1",
                          "onboarding.audit-checkpointed.v1", "onboarding.heartbeat.onboarding",
                          *ONBOARDING_COMMANDS, *ONBOARDING_DEAD_LETTERS]]},
            # Its calls to identity and application: one token for each of them.
            "keycloak": {"realm": "kbi", "client": "onboarding", "secret": "ONBOARDING_CLIENT_SECRET",
                         "audiences": ["identity", "application"]},
            "connector": True,
        },
        "test": {
            "port": "28204",
            "scheme": "https",
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "onboarding",
                         "clients": {"bff": [], "e2e-operator": ["operator"]},
                         "fuzzers": ["bff", "e2e-operator"]},
            # A second identity of the test stack only: it reads what the outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "ONBOARDING_E2E_KAFKA_PASSWORD", "write_prefixes": [],
                       "read_topics": ["onboarding.audit-recorded.v1"], "groups": ["e2e"]}],
            # New applications are off by default; the test stack turns them on. The simulator stands in for
            # identity: its codes are known, so a journey can start without an SMS.
            "env": {"ONBOARDING_NEW_APPLICATIONS": "true",
                    "ONBOARDING_IDENTITY_URL": "https://simulator:8443",
                    "ONBOARDING_STEP_KEYS_URI": "https://simulator:8443/v1/keys"},
            "checks": [{"name": "the application was stored",
                        "sql": "select exists (select 1 from application_workflow)"}],
        },
    },
    "integration": {
        "image": "INTEGRATION_IMAGE",
        "secrets": {name: "password" for name in (
            "INTEGRATION_DB_PASSWORD", "INTEGRATION_DB_RUNTIME_PASSWORD", "INTEGRATION_DB_RELAY_PASSWORD",
            "INTEGRATION_KAFKA_PASSWORD", "INTEGRATION_CLIENT_SECRET")},
        "settings": {},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "https://127.0.0.1:18203/actuator/health/readiness",
        "smoke": ["https://127.0.0.1:18203/actuator/health/liveness"],
        "database": {"container": "integration-db", "name": "integration", "owner": "integration",
                     "ownerSecret": "INTEGRATION_DB_PASSWORD", "runtime": "integration_app",
                     "runtimeSecret": "INTEGRATION_DB_RUNTIME_PASSWORD", "relay": "integration_relay",
                     "roles": {"integration_relay": {"secret": "INTEGRATION_DB_RELAY_PASSWORD",
                                                     "replication": True}},
                     "backups": "integration-db-backups", "network": "integration-data"},
        # An onboarding service: a backup never outlives this (PRD-003 FR-025, DEC-019 Q6).
        "expireAfterDays": 35,
        "platform": {
            "kafka": {"user": "integration", "secret": "INTEGRATION_KAFKA_PASSWORD",
                      "write_prefixes": ["integration."],
                      "read_topics": INTEGRATION_CONSUMED + INTEGRATION_DEAD_LETTERS, "groups": ["integration"],
                      "topics": [(name, 3) for name in [
                          "integration.audit-recorded.v1", "integration.audit-checkpointed.v1",
                          "integration.e-signature-completed.v1", "integration.heartbeat.integration",
                          *INTEGRATION_DEAD_LETTERS]]},
            # Its calls to document, to read the images of the eKYC checks.
            "keycloak": {"realm": "kbi", "client": "integration", "secret": "INTEGRATION_CLIENT_SECRET",
                         "audiences": ["document"]},
            "connector": True,
        },
        "test": {
            "port": "28203",
            "scheme": "https",
            # The callers carry the client names that the operations allow.
            "identity": {"container": "keycloak", "realm": "kbi", "audience": "integration",
                         "clients": {**{caller: [] for caller in INTEGRATION_CALLERS}, "e2e-operator": ["operator"]},
                         "fuzzers": [*INTEGRATION_CALLERS, "e2e-operator"]},
            # The eKYC vendor operations read images from the document service, which this stack does
            # not run: they answer 503 by design, which the fuzzer would report.
            "excluded": ["--exclude-path-regex", "^/v1/ekyc-vendor/"],
            # A second identity of the test stack only: it writes as onboarding and reads what the
            # outbox relay publishes.
            "kafka": [{"user": "e2e", "secret": "INTEGRATION_E2E_KAFKA_PASSWORD", "write_prefixes": ["onboarding."],
                       "read_topics": ["integration.audit-recorded.v1", "integration.e-signature-completed.v1"],
                       "groups": ["e2e"], "topics": [("onboarding.status-changed.v1", 3)]}],
            "checks": [{"name": "the status event was processed",
                        "sql": "select exists (select 1 from inbox_event)"}],
        },
    },
}
PROJECT = "kbi-local"  # the Compose project name in deploy/local/compose.yaml
# The PostgreSQL image of the databases, used to take and restore backups; the self-test keeps it in
# step with deploy/local/compose.yaml.
PROMETHEUS_IMAGE = "prom/prometheus:v3.16.0@sha256:e04987641b57704f408e31f6373ba4138ecf27cb4a165d24aabb6c38fddd0f06"
DATABASE_IMAGE = "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73"
# The Debian image of the same major release, for dumps and restores: it holds GnuPG and bash, which
# the Alpine image of the databases lacks.
BACKUP_IMAGE = "postgres:17@sha256:00bac32e99d4924150fa2a55aa5ae7ef0cea493b04f9484af55219ca20152a57"
# AES-256 with the service's own key, which reaches gpg on a descriptor and never a command line
# (PRD-003 FR-025 and NFR-006, DEC-035).
GPG = "gpg --batch --quiet --no-symkey-cache --passphrase-fd 3"
# Both kinds of dump a backups volume can hold: encrypted ones, and those from before encryption.
DUMPS = "*.dump *.dump.gpg"
BACKUPS_KEPT = 5
# A service whose backups expire raises an alert when it had no successful backup for this long.
BACKUP_ALERT_HOURS = 26
# scripts/backup.py drills every 30 days; PRD-003 NFR-008 allows 90 between two passed drills.
DRILL_ALERT_DAYS = 40
COMMAND_TIMEOUT = 1800  # seconds; a Docker that stopped answering must not hang a run for hours

for _name, _config in SERVICES.items():
    if "database" in _config:
        _config["database"]["backupKeySecret"] = f"{_name.upper()}_BACKUP_KEY"
        _config["secrets"][_config["database"]["backupKeySecret"]] = "password"



class DeliveryError(Exception):
    pass


class Shell:
    """External effects, replaced in scripts/test-deliver-local.py."""

    def run(self, command, env=None, input=None, check=True):
        try:
            result = subprocess.run(command, cwd=REPO, text=True, capture_output=True, input=input,
                                    env={**os.environ, **(env or {})}, timeout=COMMAND_TIMEOUT)
        except subprocess.TimeoutExpired:
            raise DeliveryError(f"{' '.join(command[:3])} ... did not finish within {COMMAND_TIMEOUT} s") from None
        if check and result.returncode != 0:
            raise DeliveryError(f"{' '.join(command[:3])} ... failed ({result.returncode}): "
                                f"{(result.stderr or result.stdout).strip()[-600:]}")
        return result

    def get(self, url, ca=None):
        """HTTP status and body of a GET, or (0, error) when nothing answers. `ca` is the PEM of
        the authority that an https URL is checked against."""
        try:
            context = ssl.create_default_context(cadata=ca) if ca else None
            with urllib.request.urlopen(url, timeout=10, context=context) as response:
                return response.status, response.read().decode("utf-8", "replace")
        except urllib.error.HTTPError as error:
            return error.code, ""
        except OSError as error:
            return 0, str(error)

    def post(self, url, body, ca=None):
        """HTTP status of a POST of JSON to a port of this machine, or 0 when nothing answers; `ca` is
        the certificate of the only authority an https address may be signed by."""
        request = urllib.request.Request(url, data=body, headers={"Content-Type": "application/json"})
        try:
            context = ssl.create_default_context(cadata=ca) if ca else None
            with urllib.request.urlopen(request, timeout=10, context=context) as response:
                return response.status
        except urllib.error.HTTPError as error:
            return error.code
        except OSError:
            return 0

    def tool(self, name):
        return self.run([sys.executable, str(REPO / "scripts/tools.py"), "path", name]).stdout.strip()

    def keychain_get(self, name):
        result = self.run(["security", "find-generic-password", "-a", os.environ.get("USER", ""), "-s",
                           KEYCHAIN + name, "-w"], check=False)
        return result.stdout.strip() if result.returncode == 0 else None

    def keychain_set(self, name, value):
        if not SAFE.fullmatch(value):
            raise DeliveryError(f"{name}: refusing to store a value with unexpected characters")
        # Through stdin, so the value never appears in a process list.
        self.run(["security", "-i"], input=f"add-generic-password -U -a {os.environ.get('USER', '')} "
                                           f"-s {KEYCHAIN}{name} -w {value}\n")

    def state(self, service):
        file = STATE / f"{service}.json"
        return json.loads(file.read_text(encoding="utf-8")) if file.is_file() else {}

    def save_state(self, service, state):
        STATE.mkdir(parents=True, exist_ok=True)
        (STATE / f"{service}.json").write_text(json.dumps(state, indent=2) + "\n", encoding="utf-8")


def generate(kind, sh):
    if kind == "password":
        return random.token_urlsafe(32)
    if kind == "aes256":
        return base64.b64encode(os.urandom(32)).decode()
    if kind == "rsa":
        pem = sh.run(["openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:3072"]).stdout
        return "".join(line for line in pem.splitlines() if line and not line.startswith("-----"))
    if kind == "ec":
        pem = sh.run(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256"]).stdout
        return "".join(line for line in pem.splitlines() if line and not line.startswith("-----"))
    raise DeliveryError(f"unknown secret kind {kind}")


def public_key(private_key, sh):
    """The Base64 SubjectPublicKeyInfo of an RSA or EC private key (PKCS#8 Base64 body); the key travels
    to openssl on stdin, never on a command line."""
    pem = "-----BEGIN PRIVATE KEY-----\n" + private_key + "\n-----END PRIVATE KEY-----\n"
    out = sh.run(["openssl", "pkey", "-pubout"], input=pem).stdout
    return "".join(line for line in out.splitlines() if line and not line.startswith("-----"))


def derived(env, sh):
    """What the environment derives from its secrets: the public keys services get of a private key."""
    for config in SERVICES.values():
        for name, private in config.get("public", {}).items():
            env[name] = public_key(env[private], sh)
    return env


def socket_group(sh):
    """The group that owns the engine's socket inside a container (0 on Docker Desktop): a service
    that mounts it, and does not run as root, joins that group."""
    result = sh.run(["docker", "run", "--rm", "--network", "none", "-v", "/var/run/docker.sock:/var/run/docker.sock",
                     DATABASE_IMAGE, "stat", "-c", "%g", "/var/run/docker.sock"])
    return result.stdout.strip() or "0"


def backup_rules(names):
    """Two alerts for each service whose backups expire: no successful backup for 26 hours, after which a
    service would in time have none left (SAD-003 Backups), and no passed restore drill for 40 days (PRD-003
    NFR-008). scripts/backup.py sends both metrics."""
    rules = ["groups:", "  - name: backups", "    rules:"]
    for name in names:
        series = f'kbi_backup_newest_seconds{{job="kbi/{name}"}}[30d]'
        rules += ["      - alert: BackupMissing",
                  "        expr: |",
                  f"          time() - last_over_time({series}) > {BACKUP_ALERT_HOURS * 3600}",
                  f"          or absent_over_time({series})",
                  "        for: 15m",
                  "        labels:",
                  "          severity: critical",
                  f"          service: {name}",
                  "        annotations:",
                  f"          summary: {name} has had no successful backup for {BACKUP_ALERT_HOURS} hours"]
        series = f'kbi_restore_drill_passed_seconds{{job="kbi/{name}"}}[30d]'
        rules += ["      - alert: RestoreDrillOverdue",
                  "        expr: |",
                  f"          time() - last_over_time({series}) > {DRILL_ALERT_DAYS * 86400}",
                  f"          or absent_over_time({series})",
                  "        for: 2h",
                  "        labels:",
                  "          severity: critical",
                  f"          service: {name}",
                  "        annotations:",
                  f"          summary: {name} has had no passed restore drill for {DRILL_ALERT_DAYS} days"]
    return ("\n".join(rules) + "\n").encode()


def prometheus_files(backed_up=()):
    """Prometheus's configuration, the SLO rules Sloth generated from each service's slo.yaml
    (DEC-013 K38 Q2, Q3) and the alerts a service writes itself (alert-rules.yaml), by their path in the
    configuration volume."""
    files = {"prometheus.yml": (REPO / "deploy/local/prometheus.yml").read_bytes()}
    for name in SERVICES:
        files[f"rules/{name}.yaml"] = (REPO / "services" / name / "slo-rules.yaml").read_bytes()
        alerts = REPO / "services" / name / "alert-rules.yaml"
        if alerts.is_file():
            files[f"rules/{name}-alerts.yaml"] = alerts.read_bytes()
    if backed_up:
        files["rules/backups.yaml"] = backup_rules(backed_up)
    return files


def provision_prometheus(sh, env, project=None, backed_up=()):
    """Copy Prometheus's files into its configuration volume, as a tar on stdin (no host mount), and
    restart it so that it loads them."""
    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w") as archive:
        for path, data in sorted(prometheus_files(backed_up).items()):
            info = tarfile.TarInfo(path)
            info.size, info.mode = len(data), 0o444
            archive.addfile(info, io.BytesIO(data))
    compose(sh, env, "create", "prometheus", project=project)
    sh.run(["docker", "run", "--rm", "-i", "--network", "none", "--entrypoint", "sh",
            "-v", f"{project or PROJECT}_prometheus-config:/etc/prometheus", PROMETHEUS_IMAGE, "-c",
            "rm -rf /etc/prometheus/rules /etc/prometheus/prometheus.yml && base64 -d | tar -x -C /etc/prometheus"],
           input=base64.b64encode(buffer.getvalue()).decode("ascii"))
    compose(sh, env, "up", "-d", "--force-recreate", "--wait", "prometheus", project=project)


def ensure_secrets(sh, say):
    """The environment of every deployable service, creating missing secrets in the Keychain."""
    env = {}
    for service in SERVICES.values():
        env.update(service["settings"])
        for name in service.get("optional", []):
            env[name] = sh.keychain_get(name) or ""
        for name, kind in service["secrets"].items():
            value = sh.keychain_get(name)
            if value is None:
                value = generate(kind, sh)
                sh.keychain_set(name, value)
                say(f"  created {name} in the Keychain ({KEYCHAIN}{name})")
            env[name] = value
    if any("platform" in service for service in SERVICES.values()):
        for name, kind in platform_local.SECRETS.items():
            value = sh.keychain_get(name)
            if value is None:
                value = generate(kind, sh)
                sh.keychain_set(name, value)
                say(f"  created {name} in the Keychain ({KEYCHAIN}{name})")
            env[name] = value
    return derived(env, sh)


def ensure_signing_key(sh, directory, say):
    """Cosign's environment and public key file; the key pair is created once, in the Keychain."""
    password = sh.keychain_get("COSIGN_PASSWORD")
    private = sh.keychain_get("COSIGN_PRIVATE_KEY")
    public = sh.keychain_get("COSIGN_PUBLIC_KEY")
    if not (password and private and public):
        password = random.token_urlsafe(32)
        sh.run([sh.tool("cosign"), "generate-key-pair", "--output-key-prefix", str(directory / "cosign")],
               env={"COSIGN_PASSWORD": password})
        private = base64.b64encode((directory / "cosign.key").read_bytes()).decode()
        public = base64.b64encode((directory / "cosign.pub").read_bytes()).decode()
        (directory / "cosign.key").unlink()
        for name, value in (("COSIGN_PASSWORD", password), ("COSIGN_PRIVATE_KEY", private),
                            ("COSIGN_PUBLIC_KEY", public)):
            sh.keychain_set(name, value)
        say("  created the Cosign signing key in the Keychain (kbi-local/COSIGN_*)")
    key = directory / "cosign.pub"
    key.write_bytes(base64.b64decode(public))
    return {"COSIGN_PASSWORD": password, "COSIGN_PRIVATE_KEY": base64.b64decode(private).decode()}, key


def compose(sh, env, *args, input=None, project=None):
    """docker compose on deploy/local/compose.yaml; another project name gives a separate stack."""
    named = ["-p", project] if project else []
    # A throwaway test stack adds a file that publishes what the local stack keeps inside (SAD-004).
    added = ["-f", env[OVERRIDE]] if env.get(OVERRIDE) else []
    # The simulators have a Compose profile of their own (SAD-002); the local stack always has them.
    return sh.run(["docker", "compose", "-f", str(COMPOSE), *added, "--profile", "simulators", *named, *args],
                  env=env, input=input)


def psql(sh, env, database, sql, project=None):
    """Run SQL as the owner inside the database container; the SQL travels on stdin."""
    return compose(sh, env, "exec", "-T", database["container"], "psql", "-v", "ON_ERROR_STOP=1", "-At", "-q",
                   "-U", database["owner"], "-d", database["name"], input=sql, project=project).stdout.strip()


def schemaless(sh, env, database):
    """Whether the database holds no table at all; only a clear answer counts."""
    return psql(sh, env, database, "select exists (select 1 from pg_tables where schemaname not in "
                                   "('pg_catalog', 'information_schema'))") == "f"


def provision_runtime_role(sh, env, database, project=None):
    """Create or update the runtime role; migrations grant it data access (DEC-013 K26 Q1)."""
    role, password = database["runtime"], env[database["runtimeSecret"]]
    psql(sh, env, database, project=project, sql=f"""
do $$ begin
  if not exists (select from pg_roles where rolname = '{role}') then create role {role} login; end if;
end $$;
alter role {role} with login nosuperuser nocreatedb nocreaterole noinherit password '{password}';
""")
    for name, extra in database.get("roles", {}).items():
        replication = "replication" if extra.get("replication") else "noreplication"
        psql(sh, env, database, project=project, sql=f"""
do $$ begin
  if not exists (select from pg_roles where rolname = '{name}') then create role {name} login; end if;
end $$;
alter role {name} with login nosuperuser nocreatedb nocreaterole noinherit {replication} password '{env[extra["secret"]]}';
""")


def backup_command(database, script):
    """A one-off container on the database's network with the backups volume; PGPASSWORD and
    BACKUP_KEY come from the environment of this process, never from a command line."""
    return ["docker", "run", "--rm", "--network", f"{PROJECT}_{database['network']}", "-e", "PGPASSWORD",
            "-e", "BACKUP_KEY", "-v", f"{PROJECT}_{database['backups']}:/backups", BACKUP_IMAGE, "bash", "-c",
            script]


def decrypt_lines():
    """Shell lines that set $restorable to the plain form of the dump $backup, in /tmp, which the
    caller mounts in memory. A dump from before encryption is restored as it is."""
    return ('case "$backup" in\n'
            f'*.gpg) restorable=/tmp/restorable.dump; {GPG} --decrypt -o "$restorable" "$backup" 3<<KEY\n'
            '$BACKUP_KEY\n'
            'KEY\n'
            ';;\n'
            '*) restorable="$backup" ;;\n'
            'esac\n')


def backup(sh, env, database, label, keep=BACKUPS_KEPT):
    """pg_dump in custom format, encrypted while it is written, so that no plain dump reaches the
    volume; with `keep`, only that many dumps stay (DEC-013 K26 Q2). Without it
    the dumps of a service leave by age instead (expire)."""
    name = f"{datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')}-{label}.dump.gpg"
    dump = f"pg_dump -h {database['container']} -U {database['owner']} -d {database['name']} -Fc"
    script = (f"set -o pipefail; cd /backups; {{ {dump} | {GPG} --symmetric --cipher-algo AES256 "
              f'-o {name}.part 3<<<"$BACKUP_KEY" && mv {name}.part {name}; }} '
              f"|| {{ rm -f {name}.part; exit 1; }}")
    if keep:
        # ls fails for the pattern that matches nothing, which must not fail the backup.
        script += f"; set +o pipefail; ls -1t -- {DUMPS} 2>/dev/null | tail -n +{keep + 1} | xargs -r rm --"
    sh.run(backup_command(database, script), env={"PGPASSWORD": env[database["ownerSecret"]],
                                                  "BACKUP_KEY": env[database["backupKeySecret"]]})
    return name


def expiry_script(days):
    """Removes what is older than `days` from the backup volumes of one service, an hour early so that an
    hourly run leaves nothing older: every dump, also one of the last BACKUPS_KEPT delivery dumps, which
    are otherwise the only dumps removed by count (PRD-003 FR-025, DEC-019 Q6). Object manifests leave by
    the same age, and with them the objects that no other manifest names. The signature files stay: they
    hold hashes only, and verification needs every day."""
    minutes = days * 24 * 60 - 60
    return ("set -e; cd /backups; "
            f"ls -1t -- {DUMPS} 2>/dev/null | grep -e '-before-' | tail -n +{BACKUPS_KEPT + 1} | xargs -r rm --; "
            f"find . -maxdepth 1 \\( -name '*.dump' -o -name '*.dump.gpg' -o -name '*.part' \\) "
            f"-mmin +{minutes} -delete; "
            "if [ -d /objects ]; then cd /objects; "
            f"find . -maxdepth 1 -name '*.manifest*' -mmin +{minutes} -delete; "
            'for file in objects/*; do [ -f "$file" ] || continue; '
            'grep -qhs " ${file##*/}$" ./*.manifest ./*.manifest.part || rm -- "$file"; done; fi')


def expire(sh, config):
    """Applies the age limit of a service's backups; nothing for a service without one."""
    days = config.get("expireAfterDays")
    if not days:
        return
    database, objects = config["database"], config.get("objects")
    volumes = ["-v", f"{PROJECT}_{database['backups']}:/backups"]
    if objects:
        volumes += ["-v", f"{PROJECT}_{objects['backups']}:/objects"]
    sh.run(["docker", "run", "--rm", "--network", "none", *volumes, DATABASE_IMAGE, "sh", "-c",
            expiry_script(days)])


def provision_bucket(sh, env, objects, project=None):
    """Start the object store and create its bucket if it is missing."""
    compose(sh, env, "up", "-d", "--wait", objects["container"], project=project)
    compose(sh, env, "exec", "-T", objects["container"], "sh", "-c", object_storage.bucket_script(objects),
            project=project)


def store_certificates(objects):
    """The certificate volume of a store that serves TLS; None for one that does not."""
    return f"{PROJECT}_{objects['container']}-certs" if objects.get("tls") else None


def object_listing(sh, env, database, objects):
    """The "<key> <SHA-256>" lines of the objects the database names; empty before the schema has them."""
    command = ["docker", "run", "--rm", "-i", "--network", f"{PROJECT}_{database['network']}",
               "-e", "PGPASSWORD", DATABASE_IMAGE, "psql", "-X", "-v", "ON_ERROR_STOP=1", "-At", "-q",
               "-h", database["container"], "-U", database["owner"], "-d", database["name"]]

    def query(sql):
        return sh.run(command, env={"PGPASSWORD": env[database["ownerSecret"]]}, input=sql).stdout.strip()

    if query(f"select to_regclass('public.{objects['table']}') is not null") != "t":
        return ""
    return query(objects["listing"])


# `cp -n` of this image's shell skips a whole directory that exists, so the files are copied one by one.
COPY_NEW_FILES = ('set -e; mkdir -p /backups/files; for file in /files/*; do [ -e "$file" ] || continue; '
                  '[ -e "/backups/files/${file##*/}" ] || cp "$file" /backups/files/; done')


def backup_all(sh, env, config, label):
    """Back up the database and, after it, the objects it names and the service's files; returns the
    dump's name."""
    database, objects = config["database"], config.get("objects")
    expiring = config.get("expireAfterDays")
    saved = backup(sh, env, database, label, keep=None if expiring else BACKUPS_KEPT)
    if objects:
        try:
            object_storage.backup(sh, env, objects, f"{PROJECT}_{objects['network']}",
                                  f"{PROJECT}_{objects['backups']}",
                                  object_listing(sh, env, database, objects), saved,
                                  keep=None if expiring else object_storage.MANIFESTS_KEPT,
                                  certs=store_certificates(objects))
        except object_storage.ObjectStorageError as error:
            raise DeliveryError(str(error)) from None
    if config.get("files"):
        # Each file is written once, so a copy is never overwritten and a removed file stays in the backup.
        sh.run(["docker", "run", "--rm", "--network", "none", "-v", f"{PROJECT}_{config['files']}:/files:ro",
                "-v", f"{PROJECT}_{database['backups']}:/backups", DATABASE_IMAGE, "sh", "-c",
                COPY_NEW_FILES])
    expire(sh, config)
    return saved


def provenance(service, version, commit, started):
    """An SLSA v1 provenance predicate: what was built, from which commit, by which builder."""
    return {
        "buildDefinition": {
            "buildType": "https://kbi.local/deliver-local/v1",
            "externalParameters": {"service": service, "version": version,
                                   "dockerfile": f"services/{service}/Dockerfile"},
            "resolvedDependencies": [{"uri": "git+local", "digest": {"gitCommit": commit}}],
        },
        "runDetails": {
            "builder": {"id": BUILDER},
            "metadata": {"invocationId": str(uuid.uuid4()), "startedOn": started,
                         "finishedOn": datetime.now(timezone.utc).isoformat(timespec="seconds")},
        },
    }


def healthy(sh, config, ca=None):
    def get(url):
        return sh.get(url, ca) if ca else sh.get(url)

    if health := config.get("health"):
        status, body = get(health)
        if status != 200 or '"UP"' not in body:
            return f"health {health} answered {status}"
    for check in config["smoke"]:
        url, expected = (check, 200) if isinstance(check, str) else (check["url"], check["status"])
        status, _ = get(url)
        if status != expected:
            return f"smoke test {url} answered {status}, not {expected}"
    return None


def verification_mode():
    """Whether delivery blocks on a failed check or reports a warning (DEC-012)."""
    return verification.mode(REPO)


def checked(name, status, output, refusal, say):
    """Judge a delivery check; refuse in block mode, warn in warning mode (DEC-012)."""
    result = verification.outcome(status, repo=REPO, current_mode=verification_mode())
    if result == "failed":
        raise DeliveryError(refusal)
    if result == "warning":
        say(f"  WARNING: {refusal.split(';')[0]} (DEC-012 warning mode)")


def release_cli(sh, image, path, service, version):
    """Copies the command line out of the released image."""
    releases = REPO / "deploy/local/.state/releases"
    releases.mkdir(parents=True, exist_ok=True)
    jar = releases / f"{service}-cli-{version}.jar"
    container = sh.run(["docker", "create", image]).stdout.strip()
    try:
        sh.run(["docker", "cp", f"{container}:{path}", str(jar)])
    finally:
        sh.run(["docker", "rm", container], check=False)
    return jar


def deliver(service, sh=None, say=print):
    sh = sh or Shell()
    if service not in SERVICES:
        raise DeliveryError(f"unknown service {service}; deployable: {', '.join(SERVICES)}")
    config = SERVICES[service]
    if sh.run(["git", "status", "--porcelain"]).stdout.strip():
        raise DeliveryError("uncommitted changes: commit them first, a release is built from a commit")
    commit = sh.run(["git", "rev-parse", "HEAD"]).stdout.strip()
    tag, previous_version = release_version.last_release(service)
    version = release_version.next_version(previous_version, release_version.pom_version(service),
                                           release_version.commits_since(service, tag))
    if version is None:
        say(f"{service}: nothing to release since {tag}.")
        return 0
    started = datetime.now(timezone.utc).isoformat(timespec="seconds")
    say(f"{service} {version} from {commit[:12]}")

    env = ensure_secrets(sh, say)
    state = sh.state(service)
    for other, other_config in SERVICES.items():
        env[other_config["image"]] = sh.state(other).get("current", "scratch")
    if config.get("socket"):
        env["DOCKER_SOCKET_GID"] = socket_group(sh)
    compose(sh, env, "up", "-d", "--wait", "registry")

    tagged = f"{REGISTRY}/kbi/{service}:{version}"
    say("- build once and push")
    sh.run(["docker", "build", "--quiet", "-f", f"services/{service}/Dockerfile", "-t", tagged,
            "--label", f"org.opencontainers.image.version={version}",
            "--label", f"org.opencontainers.image.revision={commit}", "."])
    sh.run(["docker", "push", "--quiet", tagged])
    digests = sh.run(["docker", "inspect", "--format", "{{json .RepoDigests}}", tagged]).stdout
    image = next((d for d in json.loads(digests) if d.startswith(f"{REGISTRY}/kbi/{service}@sha256:")), None)
    if image is None:
        raise DeliveryError(f"{tagged} has no digest in {REGISTRY}")
    say(f"  {image}")

    say("- check the image")
    result = sh.run([sys.executable, str(REPO / "scripts/check-image.py"), "--image", image, service], check=False)
    checked(f"image {service}", result.returncode, result.stdout,
            f"{image} failed its checks (scripts/check-image.py); nothing was deployed", say)

    say("- sign, attest and verify")
    cosign = sh.tool("cosign")
    with tempfile.TemporaryDirectory(prefix="kbi-delivery-") as temporary:
        directory = Path(temporary)
        os.chmod(directory, 0o700)
        signing, public_key = ensure_signing_key(sh, directory, say)
        container = sh.run(["docker", "create", image]).stdout.strip()
        try:
            sh.run(["docker", "cp", f"{container}:{config['sbom']}", str(directory / "sbom.json")])
        finally:
            sh.run(["docker", "rm", container], check=False)
        (directory / "provenance.json").write_text(json.dumps(provenance(service, version, commit, started)))
        key = ["--key", "env://COSIGN_PRIVATE_KEY"]
        sh.run([cosign, "sign", *key, *COSIGN_FLAGS, image], env=signing)
        sh.run([cosign, "attest", *key, *COSIGN_FLAGS, "--type", "cyclonedx", "--predicate",
                str(directory / "sbom.json"), image], env=signing)
        sh.run([cosign, "attest", *key, *COSIGN_FLAGS, "--type", "slsaprovenance1", "--predicate",
                str(directory / "provenance.json"), image], env=signing)
        result = sh.run([cosign, "verify", "--key", str(public_key), *VERIFY_FLAGS, image], check=False)
        checked(f"signature {service}", result.returncode, result.stdout,
                f"{image}: the signature does not verify; nothing was deployed", say)
        for kind in ("cyclonedx", "slsaprovenance1"):
            result = sh.run([cosign, "verify-attestation", "--key", str(public_key), *VERIFY_FLAGS, "--type", kind,
                             image], check=False)
            checked(f"attestation {kind} {service}", result.returncode, result.stdout,
                    f"{image}: the {kind} attestation does not verify; nothing was deployed", say)

    say("- end-to-end tests against a throwaway stack")
    # The digest runs with fresh data and its own ports; the deployment below happens only after
    # its workflows pass (DEC-013 K25 Q3), so the persistent data is never used by tests. Then the
    # release deployed now runs against the schema the new digest migrated (DEC-013 K32 Q2).
    previous = state.get("current")
    tests = [sys.executable, str(REPO / "scripts/test-deployed.py"), service, "--image", image]
    if previous:
        tests += ["--previous", previous]
    result = sh.run(tests, check=False)
    checked(f"deployed tests {service}", result.returncode, result.stdout,
            f"{image} failed its end-to-end tests or the previous release failed against its "
            "schema (scripts/test-deployed.py); nothing was deployed", say)

    used, ca = config.get("platform"), None
    if used:
        say("- platform: certificates, identities, access rules and keys")
        platform_local.ensure_ca(sh, env, say)
        ca = platform_local.authority(env)[1]
        env.update(platform_local.build_images(sh))
        # Compose creates the service's container for its certificate volume; it starts below.
        env[config["image"]] = image
        platform_local.provision(sh, env, compose, kafka=[used["kafka"]] if "kafka" in used else [],
                                 bao=[used["bao"]] if "bao" in used else [],
                                 services=[service] if "database" in config else [],
                                 stateless=[] if "database" in config else [service],
                                 clients=[used["keycloak"]] if "keycloak" in used else [], say=say,
                                 stores=[config["objects"]["container"]] if config.get("objects", {}).get("tls") else [])

    database, saved = config.get("database"), None
    if database:
        say("- database: runtime role and backup")
        compose(sh, env, "up", "-d", "--wait", database["container"])
        provision_runtime_role(sh, env, database)
        if config.get("objects"):
            provision_bucket(sh, env, config["objects"])
        saved = backup_all(sh, env, config, f"before-{version}")
        say(f"  backup {saved} in volume {PROJECT}_{database['backups']}")

        if previous is None and schemaless(sh, env, database):
            # Before the first release has started, no migration has run. Once a release was deployed,
            # an empty database is a loss and the drill fails on it.
            say("- no restore drill: the database has no schema yet and no release was deployed")
        else:
            say("- restore drill of the backup")
            # The backup must restore before the new release migrates the data (STD-DB-09, STD-REL-09);
            # the passwords reach the drill as environment variables.
            secrets = {name: env[name] for name in (database["ownerSecret"], database["runtimeSecret"],
                                                    database["backupKeySecret"])}
            command = [sys.executable, str(REPO / "scripts/restore-drill.py"), service, "--backup", saved]
            if config.get("restoreCheck"):
                # The new release checks the restored copy; the one deployed may not know how.
                command += ["--image", image]
            result = sh.run(command, env=secrets, check=False)
            for line in result.stdout.splitlines()[:2]:
                say(f"  {line.strip()}")
            checked(f"restore drill {service}", result.returncode, result.stdout,
                    f"backup {saved} failed its restore drill (scripts/restore-drill.py); nothing was deployed", say)

    say("- metrics and traces: Prometheus configuration, SLO rules and Jaeger")
    provision_prometheus(sh, env, backed_up=[name for name, other in SERVICES.items() if other.get("expireAfterDays")
                                              and (name == service or sh.state(name).get("current"))])
    # The services send their traces there; nothing else starts it.
    compose(sh, env, "up", "-d", "--wait", "jaeger")

    say("- deploy by digest")
    env[config["image"]] = image
    problem = None
    try:
        compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", service)
        if used and used.get("connector"):
            # After the migrations, which create the publication the connector reads.
            platform_local.register_connector(sh, env, compose, service,
                                              platform_local.connector_config(service, database))
    except (DeliveryError, platform_local.PlatformError) as error:
        problem = f"not healthy: {error}"
    problem = problem or healthy(sh, config, ca)
    if problem:
        say(f"  {problem}")
        if previous:
            # The previous release passed against this schema before deploying (DEC-013 K32 Q2), so the
            # rollback keeps what was written meanwhile; the backup stays for a manual restore (Q3).
            kept = f", keeping the data; backup {saved} stays available" if saved else ""
            say(f"- roll back to {previous}{kept}")
            env[config["image"]] = previous
            compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", service)
        else:
            say("  no previous version to roll back to; stopping the service")
            compose(sh, env, "stop", service)
        raise DeliveryError(f"{service} {version} was not deployed: {problem}")

    sh.save_state(service, {"current": image, "previous": previous, "version": version, "commit": commit,
                            "deployedAt": datetime.now(timezone.utc).isoformat(timespec="seconds")})
    if config.get("cli"):
        say(f"- command line: {release_cli(sh, image, config['cli'], service, version)}")
    # An annotated tag carries the release notes from the commits (DEC-013 K27 Q1).
    release_notes = changelog.notes(release_version.commits_since(service, tag)) or "No releasable changes."
    sh.run(["git", "tag", "-a", "--cleanup=verbatim", f"{service}-v{version}", "-m", f"{service} {version}\n\n{release_notes}", commit])
    say(f"{service} {version} is deployed: {image}; tagged {service}-v{version}.")
    if config.get("expireAfterDays"):
        say("- daily backups")
        result = sh.run([sys.executable, str(REPO / "scripts/backup.py"), service, "--schedule"], check=False)
        if result.returncode != 0:
            raise DeliveryError(f"{service} {version} is deployed, but its daily backup is not scheduled: "
                                f"{(result.stderr or result.stdout).strip()[-600:]}")
    return 0


def main(argv):
    if len(argv) != 1 or argv[0].startswith("-"):
        print(__doc__, file=sys.stderr)
        return 2
    try:
        return deliver(argv[0])
    except (DeliveryError, platform_local.PlatformError) as error:
        print(f"Delivery failed: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
