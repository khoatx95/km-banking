# Local delivery

Services are delivered to Docker Compose on the developer's machine only
([DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K24). Nothing is pushed to a remote
registry or deployed elsewhere.

```sh
python3 scripts/deliver-local.py <service>
```

The deployable services are [audit](../../services/audit/README.md),
[application](../../services/application/README.md),
[onboarding](../../services/onboarding/README.md),
[identity](../../services/identity/README.md) and
[integration](../../services/integration/README.md). A service becomes deployable
when it has a `Dockerfile`, its containers in [compose.yaml](compose.yaml) and an entry in `SERVICES` of
[scripts/deliver-local.py](../../scripts/deliver-local.py), which documents the fields. A service
that needs another is delivered after it.

The script:

1. refuses uncommitted changes, because a release is built from a commit;
2. computes the next version from the service's commits
   ([release versions](../../config/commits/README.md#release-versions)) and stops when nothing
   since the last release is releasable;
3. starts the local registry on `localhost:5005`, builds the image once, pushes it and uses only
   its digest from then on;
4. checks that digest: structure test and vulnerability gate (`scripts/check-image.py`), and runs
   the end-to-end tests against it in a throwaway stack (`scripts/test-deployed.py`, below), then
   the release deployed now against the schema the new digest migrated
   ([DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K32 Q2);
5. signs it with Cosign, attests its SBOM and SLSA build provenance, and verifies all three;
6. for a service with a database, creates or updates its runtime role and, with object storage, its
   bucket, backs the database and its objects up and drills the restore; deploys the digest with
   Compose, waits for the health check and runs smoke tests; on failure it redeploys the previous
   digest and keeps the data, which the previous release was shown to handle (DEC-013 K32 Q3);
7. records the deployed and previous digest in `deploy/local/.state/` and tags the commit
   `<service>-v<version>` locally, with release notes generated from the commits
   ([release notes](../../config/commits/README.md#release-notes));
8. for a service whose backups expire, schedules its daily backup (`scripts/backup.py --schedule`)
   and fails when that does not work, with the release already deployed.

How to operate a deployed service, including restore, manual rollback and key rotation, is in its
runbook, `services/<name>/RUNBOOK.md`
([DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K27 Q2).

## Secrets

The first run creates every secret and the signing key in the macOS Keychain, under
`kbi-local/<NAME>`:

| Keychain item | Meaning |
|---|---|
| `kbi-local/COSIGN_PRIVATE_KEY`, `COSIGN_PASSWORD`, `COSIGN_PUBLIC_KEY` | Image signing key pair |
| `kbi-local/<SERVICE>_DB_PASSWORD` | Password of a service's database owner, which only Flyway uses |
| `kbi-local/<SERVICE>_DB_RUNTIME_PASSWORD` | Password of a service's runtime role, which reads and writes rows only |
| `kbi-local/LOCAL_CA_KEY`, `LOCAL_CA_CERT` | The local certificate authority |
| `kbi-local/KEYCLOAK_*`, `BAO_*`, `CONNECT_KAFKA_PASSWORD` | Secrets of the platform |
| `kbi-local/<SERVICE>_<NAME>` | The other secrets a service declares in `SERVICES`: passwords, RSA 3072 keys or AES-256 keys |

Read one with `security find-generic-password -a "$USER" -s kbi-local/<NAME> -w`.
The script passes secrets to Compose as environment variables of its process; they are never
written to a file or put on a command line.

## Running services

| Service | Address | Notes |
|---|---|---|
| gateway | `https://127.0.0.1:18300` | The only way in from outside: `/api/v1` to `bff` and `/console` to `console` ([runbook](../../services/gateway/RUNBOOK.md)); on the network `edge` only, no database; the throwaway test stack publishes it on `28300` |
| console | no published port | The pages of staff, through the gateway at `/console` ([runbook](../../services/console/RUNBOOK.md)); on the networks `edge`, `services` and `console-data`; the throwaway test stack publishes it on `28302` |
| bff | no published port | The API of the app, through the gateway at `/api/v1` ([runbook](../../services/bff/RUNBOOK.md)); on the networks `edge` and `services`, no database; the throwaway test stack publishes it on `28301` |
| audit | no published port | The audit log and its staff API ([runbook](../../services/audit/RUNBOOK.md)), database `audit-db`; the throwaway test stack publishes it on `28201` |
| application | no published port | Consent and customer data of each onboarding application ([runbook](../../services/application/RUNBOOK.md)), database `application-db`; the throwaway test stack publishes it on `28202` |
| onboarding | no published port | The workflow of each application ([runbook](../../services/onboarding/RUNBOOK.md)), database `onboarding-db`; the throwaway test stack publishes it on `28204` |
| identity | no published port | Phone verification, devices, passkeys and step tokens ([runbook](../../services/identity/RUNBOOK.md)), database `identity-db`; the throwaway test stack publishes it on `28205` |
| integration | no published port | The adapters to outside systems ([runbook](../../services/integration/RUNBOOK.md)), database `integration-db`; the throwaway test stack publishes it on `28203` |
| screening | no published port | Watchlist, blocklist and duplicate checks ([runbook](../../services/screening/RUNBOOK.md)), database `screening-db`; the throwaway test stack publishes it on `28206` |
| ekyc | no published port | Checks of the captured identity card and face ([runbook](../../services/ekyc/RUNBOOK.md)), database `ekyc-db`; the throwaway test stack publishes it on `28208` |
| risk | no published port | The risk decision about each application ([runbook](../../services/risk/RUNBOOK.md)), database `risk-db`; the throwaway test stack publishes it on `28209` |
| review | no published port | Case review by two people ([runbook](../../services/review/RUNBOOK.md)), database `review-db`; the throwaway test stack publishes it on `28210` |
| provisioning | no published port | Opening and closing of accounts ([runbook](../../services/provisioning/RUNBOOK.md)), database `provisioning-db`; the throwaway test stack publishes it on `28211` |
| notification | no published port | Push, SMS and email messages ([runbook](../../services/notification/RUNBOOK.md)), database `notification-db`; the throwaway test stack publishes it on `28212` |
| document | no published port | Files of applications, read grants and signing of the terms ([runbook](../../services/document/RUNBOOK.md)), database `document-db` and object store `document-objects` (reached by document alone, TLS); the throwaway test stack publishes it on `28207` |
| simulator | none | [Simulated providers](simulator/README.md) of integration and, in the test stack of onboarding alone, the stand-in for `identity`, reached as `simulator:8443` on the `services` network; Compose profile `simulators`, which the scripts switch on |
| Mailpit | `http://127.0.0.1:18025` | The SMTP server of the stack (`mailpit:1025`): keeps the newest 500 mails in memory, nothing leaves the machine. The throwaway test stack publishes it on `127.0.0.1:28025` |
| Kafka | `127.0.0.1:19094` | Apache Kafka 4.4, one KRaft node, volume `kbi-local_kafka-data`; services reach it as `kafka:9092` on the `events` network; TLS and a SCRAM-SHA-512 identity per service, access denied without a rule ([DEC-017](../../knowledge/decisions/DEC-017-onboarding-data-protection.md) Q1); the throwaway test stack publishes it on `127.0.0.1:29094` |
| Kafka Connect | none | Debezium relays each service's outbox ([DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md) Q3); the REST interface listens inside the container only |
| Keycloak | `https://localhost:18443` | Issues staff and service tokens, realm `kbi`, TLS only, database `keycloak-db` (DEC-019 Q2); the throwaway test stack publishes it on `28180` |
| OpenBao | none | Software key service, Transit engine; keys never leave it ([DEC-020](../../knowledge/decisions/DEC-020-onboarding-key-service.md)) |
| Registry | `http://localhost:5005` | Volume `kbi-local_registry-data`; port 5000 is taken by macOS AirPlay |
| Jaeger | `http://127.0.0.1:16686` | The newest 5,000 traces, kept in memory until Jaeger restarts; the services send them over TLS |
| Prometheus | `https://127.0.0.1:19090` | The services' metrics over OTLP, kept 30 days in `kbi-local_prometheus-data`; SLIs, error budgets and SLO alerts ([DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K38) |

Of the services only `gateway` publishes a port; the policy lets the other publishers be the tools
of the stack alone (PRD-004 AC-003). To ask a core service directly, for a health check or a repair
by hand, a container joins the network `services` for one request, checks the service's certificate
and is removed ([scripts/service-request.py](../../scripts/service-request.py)):

```sh
python3 scripts/service-request.py audit /actuator/health/readiness
KBI_TOKEN=<token> python3 scripts/service-request.py audit /v1/dead-letter-replays --method POST
```

Every container runs with a read-only root file system, no extra privileges, all capabilities
dropped, memory and CPU limits, a health check and at least 30 seconds to stop, and a published
port is bound to `127.0.0.1` ([compose.rego](../../config/conftest/policy/compose.rego)). Only named
volumes are used: on Docker Desktop for macOS, host directory mounts slow the Docker backend down
until it restarts.

Environment variables are named after their Compose service, `<SERVICE>_<NAME>` in upper snake
case (`ORDERS_TOKEN_ISSUER` for `orders`), unless a framework or image defines them: `SPRING_`,
`MANAGEMENT_`, `OTEL_`, `POSTGRES_` and `JAVA_TOOL_OPTIONS`
([DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K28 Q4).

## Platform

[scripts/platform_local.py](../../scripts/platform_local.py) issues the certificates from the local
authority, writes the configuration volumes, starts Kafka, Keycloak, OpenBao and Kafka Connect and
declares the Kafka users, topics and access rules ([DEC-021](../../knowledge/decisions/DEC-021-platform-implementation-choices.md)).
It also creates or updates the Keycloak clients with which services call each other, with one scope
for each audience ([DEC-025](../../knowledge/decisions/DEC-025-onboarding-orchestrator-choices.md)).
For `console` it also creates the sign-in flow of staff, with a password and a second factor, and
removes the retired client `review-console`
([SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md)).
Delivery runs it, and `python3 scripts/test-platform.py` verifies it in a throwaway project. A client
outside the stack trusts the local authority, whose certificate is in the Keychain item
`kbi-local/LOCAL_CA_CERT` (Base64 of the PEM).

## Data

- **Roles** ([DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K26 Q1): Flyway
  migrates as the owner `<name>`; the service connects as `<name>_app`, which cannot create, alter,
  drop or truncate anything. The script creates the role; migrations grant it data access.
- **Backups** (Q2): before each deployment, `pg_dump` writes a custom-format dump to the volume
  `kbi-local_<name>-db-backups`, encrypted while it is written with AES-256 and the key
  `kbi-local/<NAME>_BACKUP_KEY` of the Keychain (`<time>-<label>.dump.gpg`, PRD-003 FR-025,
  [DEC-035](../../knowledge/decisions/DEC-035-backup-encryption.md)). Without that key a dump cannot
  be read; keep a copy of it wherever a copy of the volume goes, apart from the copy. The last 5 are kept. The recovery point is the last backup: the
  last delivery, or at most 24 hours ago with scheduled backups
  (`python3 scripts/backup.py <name> --schedule`).
- **Expiry** (PRD-003 FR-025, [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md) Q6):
  an onboarding service (`expireAfterDays` in `SERVICES`, now `audit`, `application`, `onboarding`, `identity`, `screening`, `ekyc`, `risk`, `review`, `provisioning`, `notification`, `document` and `integration`) keeps every backup until it is
  35 days old, and of its delivery backups at most the last 5. Delivery and every run of
  `scripts/backup.py` remove what is due, so it happens while the machine is on and Docker runs.
  Delivery schedules these services' daily backup. The scheduled run also starts the restore drill
  when none passed for 30 days, and Prometheus raises `RestoreDrillOverdue` after 40 (PRD-003 NFR-008,
  [DEC-036](../../knowledge/decisions/DEC-036-scheduled-restore-drill.md)). Each run of `scripts/backup.py` sends the time of
  the newest dump to Prometheus, which raises `BackupMissing` after 26 hours without a successful
  backup. The signature copies do not expire: they hold hashes only.
  Then a restore drill (`python3 scripts/restore-drill.py <name> [--backup <file>]`) restores
  that backup into the scratch database `<name>_restore_drill`, checks its Flyway history and the
  runtime role's grants and reads, dumps and restores the live database into
  `<name>_restore_check` and compares both (Flyway history, constraints, indexes, grants, row
  counts and content digests), measures the recovery point and time, and drops both scratch
  databases. A first delivery has no drill: its database has no
  schema until the service has started once. A backup that fails its drill stops the delivery before the deployment; the report
  is in `build/reports/restore-drill/<name>.json`. A
  rollback keeps the data (DEC-013 K32 Q3); restoring is a manual step for real corruption, by hand
  (below).
  For a service with `restoreCheck` (now `audit`), the drill also restores the backup into
  `<name>_restore_chain` and runs the service's own check of its log there, from the release being
  delivered: hashes, and the signatures against the copies in the backup (PRD-003 AC-017). A backup
  older than the service keeps them fails the drill.
- **Restore by hand**, from a container on the database's network that mounts the backups volume.
  The image is `BACKUP_IMAGE` of `scripts/deliver-local.py`. The dump is decrypted completely before
  `pg_restore` starts, so a changed file restores nothing:

  ```sh
  BACKUP_KEY="$(security find-generic-password -a "$USER" -s kbi-local/<NAME>_BACKUP_KEY -w)" \
  PGPASSWORD="$(security find-generic-password -a "$USER" -s kbi-local/<NAME>_DB_PASSWORD -w)" \
  docker run --rm --network kbi-local_<name>-data -e BACKUP_KEY -e PGPASSWORD --tmpfs /tmp \
    -v kbi-local_<name>-db-backups:/backups:ro <BACKUP_IMAGE> bash -c \
    'gpg --batch --quiet --no-symkey-cache --passphrase-fd 3 -o /tmp/r.dump \
       --decrypt /backups/<file>.dump.gpg 3<<<"$BACKUP_KEY" &&
     pg_restore -h <name>-db -U <name> -d <name> --clean --if-exists --single-transaction \
       --exit-on-error /tmp/r.dump'
  ```

- **Objects**:
  an object is written once and only ever deleted. After the dump, each object the database names is
  copied once, as a file named by its SHA-256 digest, into `kbi-local_<name>-store-backups`, with a
  manifest of the dump's name; 5 manifests are kept, or all of them until they expire by age, and
  unnamed files removed. The restore drill
  restores the manifest into an empty store inside a container without a network and checks every
  object the restored database names. `python3 scripts/backup.py <name> --restore-objects <file>`
  restores them into the running store. The store is on an internal network that only its service
  joins (`<name>-objects`). A store that serves TLS (`tls` in `SERVICES`, now `document-objects`) gets a
  certificate of the local authority in the volume `kbi-local_<name>-objects-certs`, and the backup and
  restore check it.
- **Ownership** ([DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K9): each
  database is on an internal network that only its own service joins (`<name>-data`); services
  and Jaeger talk on `services`. `compose.rego` refuses another service on a database's
  network or naming its database, and the deployed-service tests show, for every pair of services
  in a stack, that one service's network cannot reach the other's database and that its roles are
  refused there.
- **Events** ([DEC-010](../../knowledge/decisions/DEC-010-event-contracts-and-broker.md)): the broker keeps
  its log in `kbi-local_kafka-data` and its generated configuration in `kbi-local_kafka-config`.
  A service's topics are declared when it is delivered, never automatically
  ([SAD-003](../../docs/architecture/SAD-003-data-platform.md) Contracts). Backups do not cover
  the broker: an event not yet consumed when its volume is lost is lost too.
- **Readers outside the platform** (PRD-003 FR-010): `crm`, `fraud` and `reporting` each have a Kafka
  identity that reads `onboarding.status-changed.v1` and writes nothing, with consumer groups named
  `<name>.<group>` and the password `kbi-local/<NAME>_KAFKA_PASSWORD` in the Keychain. From this
  machine they connect to `127.0.0.1:19094`; the broker is not published to other machines.

## Testing a deployed service

```sh
python3 scripts/test-deployed.py <service>          # end-to-end tests, as delivery runs them
python3 scripts/test-deployed.py <service> --all    # plus contract fuzzing and the ZAP API scan
```

The script starts a throwaway stack, `kbi-test-<service>`, on its own ports (the service's `test`
settings in `SERVICES`) with secrets generated in memory, runs the suites and removes the stack with
its volumes ([DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K25).
Your local deployment and its data are never touched. Any end-to-end failure, any 5xx or contract
violation, and any High ZAP alert fails; ZAP exceptions go in `config/zap/exceptions.json` with a
decided record. CI runs all three suites on `main` for every service with a `Dockerfile`. A service without an API
of its own is tested in the stack of the service that uses it (`testedBy`),
which also checks that the two work together.

The end-to-end tests read the mails the services sent from the stack's Mailpit
(`<NAME>_E2E_MAILPIT_URL`). For a service that authenticates callers, the script creates test
callers in the throwaway Keycloak with secrets generated in memory (the `identity` test setting);
the suites get tokens with the client credentials grant, and fuzzing and the ZAP scan sign in as
the first caller; `identity.fuzzers` lists the callers that fuzz in turn, for operations that only
one role reaches. A service that uses the platform gets it in the throwaway stack too, with a fresh
certificate authority.

## Metrics and SLOs

Traces and metrics travel over TLS with certificates of the local authority (PRD-003 NFR-006), so a
browser warns about `https://127.0.0.1:19090` unless it trusts that authority. A service that was
delivered before this change still sends over plain HTTP, which Jaeger and Prometheus now refuse: its
traces and metrics are lost until it is delivered again. The Jaeger page stays on plain HTTP, on this
machine only.

The services push their metrics over OTLP to Prometheus, which keeps them 30 days and evaluates the
rules that Sloth generates from each service's `slo.yaml`
([DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K38). The metrics endpoint of
the services stays closed. Delivery copies `deploy/local/prometheus.yml` and every
`services/<name>/slo-rules.yaml` into the volume `kbi-local_prometheus-config` on stdin, with no host
mount, and restarts Prometheus. Alerts are shown on its page only: no Alertmanager runs and nobody is
notified. Availability is measured only while the stack runs.

## Operating

- Status: `docker compose -f deploy/local/compose.yaml ps` (the variables must be set; use the
  script to change anything).
- Logs: `docker logs kbi-local-<service>-1`.
- Stop everything: `docker compose -f deploy/local/compose.yaml stop`.
- Verify a deployed image: `cosign verify --key <public key> --insecure-ignore-tlog=true
  --allow-http-registry <digest>`; the public key is the Keychain item `kbi-local/COSIGN_PUBLIC_KEY`,
  Base64-encoded.

## Limits

- Provenance reaches SLSA Build Level 1: this machine builds and signs.
- The image scan covers the operating-system packages; the Java libraries are scanned by the
  dependency check from the Maven build.
- Kubernetes manifests, GitOps and progressive delivery wait for a cluster.
