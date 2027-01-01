# DEC-013: Factory rules

## What

Rules of the factory that configuration, scripts and documents cite by ID (K1 to K47; the IDs are
stable and not contiguous).

- Status: decided
- Conflict / relationship IDs: none (a record of rules already decided)
- Opened: 2026-12-16
- Decided: 2026-12-16
- Decision maker: repository owner (user)
- Supersedes / superseded by: the 1-year audit period of K11 Q13f is replaced for onboarding records
  by [DEC-017](DEC-017-onboarding-data-protection.md) Q3; K9, K11 Q13e and K26 Q1 and Q2 have exceptions for
  onboarding services in [DEC-019](DEC-019-onboarding-platform-choices.md#effect-on-earlier-decisions)

## Why

The policies, registries, scripts and documents of this repository enforce or describe these rules.
This record gives each citation a target and each rule its authority.

## Where

Every file that cites a rule below: `config/` (policies, registries, the ASVS matrix, Maven,
Spectral, SQL, SonarQube and tool settings), `scripts/`, `.github/workflows/`, `deploy/`,
`tools/archunit` and `knowledge/`.

## When

From this repository's first commit, for every service. A rule changes only through a new
decision record that names the rule it changes.

## How

### Rules

A question of a rule is cited with it: "DEC-013 K11 Q13a" names question Q13a of rule K11.

| Rule | Rules in force |
|---|---|
| K1 | Every service build produces a CycloneDX JSON SBOM (pinned `cyclonedx-maven-plugin`), checked by `scripts/check-sbom.py` and kept by CI; the Maven Enforcer rejects repositories other than Maven Central; Cosign and SLSA wait for a release |
| K2 | Application services are grouped by resource: one service implements the inbound ports of its resource, with package-private helpers; inbound ports stay one per operation |
| K3 | Each record has its own file in the record folder of its layer; no record is nested in a port interface; the web adapter groups its classes by role, without package cycles |
| K4 | Every service that depends on `spring-boot-starter-mail` sets SMTP connect, read and write timeouts of at most 5, 10 and 10 seconds (`springsettings.rego`) |
| K5 | One SonarQube project for all services and no shared library; infrastructure copied between services is excluded from duplication detection only by explicit `sonar.cpd.exclusions` entries |
| K6 | The W3C trace ID is the correlation ID; services log it as `trace.id` and `span.id` in ECS |
| K7 | Calls to another service go through a Resilience4j circuit breaker |
| K8 | The C4 model in Structurizr DSL is validated with the Structurizr CLI and names every service as a container (`scripts/check-c4.py`) |
| K9 | Each database is reachable only from its own service, by network (an internal `<name>-data` network) and by credentials (`compose.rego`, `scripts/test-deployed.py`) |
| K10 | Checkstyle's `AbbreviationAsWordInName` is suppressed only for integration test classes named `*IT` under `src/test/java`, in `config/checkstyle/suppressions.xml`; `google_checks.xml` is unchanged |
| K11 | Q1: Actuator health with liveness and readiness in every service; only `health` is exposed, publicly; the `observability` capability is required. Q2: ECS structured console logs and the level convention (ERROR, WARN, INFO; DEBUG off). Q3: tracing, metric naming and business metrics follow K26. Q4: `spring-boot-starter-parent` is the approved BOM. Q5: only the default `REQUIRED` transaction propagation in production code. Q6: H2, HSQLDB and Derby are banned in every scope. Q7a: property-based testing (jqwik) waits for a release that supports JUnit 6. Q7b: jcstress and Lincheck are not adopted; relational-database services verify concurrency safety with tagged Testcontainers tests (no lost updates, one row per unique key, row locks with a timeout or optimistic version checks, conflicts retried or reported). Q8: SQLFluff (PostgreSQL dialect) and snake_case names with `pk_`, `uk_`, `fk_`, `ck_` and `ix_` prefixes. Q9a: `created_at` and `updated_at` on every table, `created_by` and `updated_by` where people change rows. Q9b: `COMMENT ON` every table and column. Q10: RFC 3339 UTC timestamps declared `format: date-time`. Q11: cursor pagination (`limit` default 20, maximum 100, `cursor`); offset only with `x-pagination: offset` and a reason; every collection query bounded. Q12: OWASP ASVS 5.0.0 Level 2 with a requirement-to-check matrix. Q13a: each POST declares `x-idempotency` with a reason. Q13b: a token endpoint is limited to 20 requests per minute per client address, with 429 and `Retry-After`. Q13c: no `@Profile` in production code; the only profile file is `application-local.yaml`, without secrets. Q13d: feature flags are boolean `@ConfigurationProperties` under `<service>.features.*`, default false, both branches tested. Q13e: OpenID Connect waits for a browser client or identity federation. Q13f: until obligations are known, accounts are kept until an administrator deletes them and audit events 1 year. Q14: every pessimistic lock declares a lock timeout |
| K18 | SonarQube Cloud (`https://sonarcloud.io`) is the quality server: the token is the Actions secret `SONAR_TOKEN` and, locally, the Keychain item `kbi-sonar-token`; `SONAR_ORGANIZATION` is required for SonarQube Cloud; the pinned SonarScanner CLI is installed by `scripts/tools.py`. Q2: local analyses are published under their branch name. Q4: the quality check runs each service's tests and imports their JaCoCo coverage (`sonar.json` `coverage`) |
| K22 | Q1: every service compiles with Error Prone's default checks; NullAway stays at error level. Q2: `-Werror` fails the build on every warning. A suppression names one check, covers one declaration, and its comment names its record |
| K23 | Q1: every relational-database service uses `spring-boot-starter-flyway`; Liquibase is rejected. Q2: every direct dependency belongs to an approved Maven group, listed in `dependencies.rego`. Q3: per-service SemVer from Conventional Commits, tagged `<service>-v<version>` |
| K24 | Q1: each service builds its image from a Dockerfile on a distroless Java 21 base, pinned by digest (runtime base refined by K34). Q2: the local deployment runs on Docker Compose. Q3: one local delivery script builds once, checks, signs and deploys by digest. Q4: images are signed with Cosign using a key kept in the macOS Keychain, with SLSA Build Level 1 provenance |
| K25 | Q1: end-to-end tests (REST Assured, classes named `*E2E`), contract fuzzing (Schemathesis) and a ZAP API scan run against a deployed service. Q2: any end-to-end failure, any 5xx or contract violation and any High ZAP alert fail. Q3: CI runs all three on `main`; local delivery runs the end-to-end tests against the new digest in a throwaway stack before deploying |
| K26 | Q1: an owner role used only by Flyway and a data-only runtime role per service database. Q2: a `pg_dump` backup before each delivery, the last 5 kept, and a restore drill in CI. Q3: traces over OTLP to a local Jaeger; metric names follow the OpenTelemetry conventions, with `kbi.<service>.` business counters |
| K27 | Q1: release notes live in the annotated release tag, generated from the commits by `scripts/changelog.py`. Q2: each deployed service has a `RUNBOOK.md` with required sections, checked by `scripts/check-docs.py` |
| K28 | Q1: the deployment entries (group A) are enforced through the delivery checks (`release-version`, `sign-and-attest`, `deploy-by-digest`, `rollback`). Q2: graceful shutdown (`server.shutdown: graceful`, a shutdown phase of at most 20 s, `stop_grace_period` of at least 30 s) and fixed-clock purge tests for every expiring table. Q3: the group C entries wait for the `hosted-environment` trigger. Q4: environment variables are named `<SERVICE>_<NAME>` in upper snake case or start with a framework prefix (STD-CFG-03) |
| K30 | Q1: Maven coordinates `com.kbi:<service>`, images `kbi/<service>`, tags `<service>-v<version>`. Q2: no HTTP session in production code. Q3: inheritance between a service's own classes only for exceptions |
| K32 | Q1: migrations from each service's version in `config/sql/expand-only.json` on are expand-only, checked in CI, with `-- contract: <reason> (DEC-NNN)` as the only exception. Q2: delivery runs the previous release against the new schema before deploying. Q3: a rollback keeps the data; the backup stays for a manual restore |
| K33 | Q1: Domain-Driven Design is a manual review item; jMolecules is not adopted. Q2: ArchUnit forbids catch-all packages (`ARCH-NO-CATCH-ALL`, ARCH-MOD-005). Q3: a CRITICAL vulnerability fails even without a fix, unless an exception expiring within 90 days accepts it. Q4: a package fails when every license it offers is forbidden or strong copyleft |
| K34 | Q1: service images run on `gcr.io/distroless/cc-debian13:nonroot` with a Java 21 runtime that `jlink` builds in the build stage |
| K38 | Q1: each service declares two SLOs over 30 days: 99.5% of requests without a server error, 95% within 500 ms. Q2: a local Prometheus receives the services' metrics over OTLP, keeps 30 days and evaluates the rules, without notifications. Q3: Sloth generates the rules, checked and unit-tested with promtool in CI. Q4: no k6 workload in the deployed-service tests; load tests wait for a load environment |
| K47 | Q1: registry entries whose only verifiers were service tests are `not-yet-applicable` with the trigger that brings them back. Q3: deployment and configuration start from a baseline without services that keeps the shared infrastructure (registry, Jaeger, Prometheus, Kafka) |

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| One record for these rules | Every citation resolves in one place | Only summaries are recorded, without rationale or evidence | Traceable rules |

## Anti-patterns

- Changing a rule here without a new decision record that names it.
- Introducing gaps in the sequential `DEC-001..DEC-NNN` numbering (`scripts/check-docs.py`).

## Verification

- `python3 scripts/check-docs.py` resolves every link to this record and its anchor, and verifies
  that active decision records are numbered sequentially (`DEC-001..DEC-NNN`).
- The registry checks and `python3 scripts/follow-ups.py --check` pass.
