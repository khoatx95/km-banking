# DEC-021: Implementation choices of the local platform

## What

Choices that building the shared platform of the local stack needed and that no earlier record or
architecture document makes.

- Status: decided
- Conflict / relationship IDs: none (implementation choices within DEC-017, DEC-019 and DEC-020)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: extends [DEC-013](DEC-013-factory-rules.md#rules) K28 Q4 with the `KC_` prefix;
  replaces for the local broker the "no authentication" of [DEC-010](DEC-010-event-contracts-and-broker.md) Q5,
  as [DEC-017](DEC-017-onboarding-data-protection.md) Q1 already decided

## Why

[SAD-003](../../docs/architecture/SAD-003-data-platform.md#deployment) says that the first publishing
service changes the local stack. It names the parts but not every setting that running them needs.

## Where

`deploy/local/`, `scripts/platform_local.py`, `scripts/test-platform.py` and
`config/conftest/policy/compose.rego`.

## When

Release 0.1.0 in the local stack. Revisit when a hosting environment is chosen.

## How

### Recommendation and question

No question was open for the user. On 2026-12-29 the user asked Claude to go ahead with the whole
suggestion and to record the decisions. The table holds what Claude chose.

| Topic | Choice | Reason |
|---|---|---|
| Kafka Connect image | Built from the broker's `apache/kafka` image with the Debezium 3.8.0 PostgreSQL plugin from Maven Central, pinned by SHA-256 | One Kafka version for broker and Connect; no second image vendor |
| Keycloak image | 26.8.4, with `kc.sh build` done in the image; TLS only, on `127.0.0.1:18443` | Starts with a read-only root file system |
| Variable names | `KC_` added to the framework prefixes of STD-CFG-03 | The image defines these names |
| Kafka listeners | SCRAM-SHA-512 over TLS for every client; the administration and inter-broker listener is bound inside the container, where the anonymous user is a super user; everything else is denied without an access rule | No administrator credential to keep; only a person who can execute in the container reaches it, and that person controls the broker anyway |
| Database TLS | `hostssl` only, enforced by `pg_hba.conf` | A client cannot choose to connect without TLS |
| Certificates | A local authority, 10 years, in the Keychain; server certificates of 825 days are issued again at each provisioning | Nothing to renew by hand |
| Key service access | Self-initialization creates one provisioner role; no root token is kept. Each caller has its own AppRole and policy | DEC-020 |
| Connector control | Connect's REST interface listens inside the container only; connectors are registered through it by delivery | SAD-003 Relay |
| Database reach | `compose.rego` lets `connect` join the data network of an onboarding database | DEC-019 Q3 |

### User decision

On 2026-12-29 the user answered "Go ahead for all with your suggestion then record your decisions / Commit
and push to dev when done". The user can change any choice of the table.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | The tested platform is the delivered one; no administrator credential on disk | Two images are built locally; anyone with `docker exec` on the broker is its administrator | PRD-003 FR-010, NFR-006 |
| Published Debezium Connect image | No plugin assembly | A second Kafka version, and a registry that the build environment could not reach | Same |
| Kafka with an administrator user | No unauthenticated listener at all | One more credential to protect and rotate | Same |

## Anti-patterns

- Opening the administration listener or Connect's REST interface outside its container.
- Granting a Kafka identity a wildcard or another service's prefix.
- Using a certificate check that is turned off to make a component start.

## Verification

- `python3 scripts/test-platform.py` starts the platform and checks the refusals and successes of Kafka,
  Keycloak, the database, OpenBao and Kafka Connect. CI runs it in `delivery-verification.yml`.
- `./scripts/check-policies.sh` and `python3 scripts/test-policies.py` check `compose.rego`.
