# 1. Verification follow-ups

## What

This record lists the principle, architecture, architecture test, standards, security gate and
pattern verifications that cannot apply yet, and what must happen before each one can. It covers:

- every entry of the [principle registry](../../config/principles/registry.json), the
  [architecture registry](../../config/architecture/registry.json), the
  [architecture test registry](../../config/architecture/tests.json), the
  [standards registry](../../config/standards/registry.json), the
  [security gate registry](../../config/standards/security-gates.json) and the
  [pattern registry](../../config/patterns/registry.json) in state `deferred` or
  `not-yet-applicable`, grouped by its trigger;
- the checks that run without a gate (`report-only`);
- the open follow-up decisions recorded in DEC-001 to DEC-008.

The tables under [How](#how) are generated from the registries by
`python3 scripts/follow-ups.py`; the rest of this document is written by hand.

## Why

[Principle verification](../principles/13-principle-verification.md),
[architecture verification](../architecture/05-architecture-verification.md),
[architecture tests](../architecture/06-architecture-tests.md),
[standards verification](../standards/14-standards-verification.md),
[security gates](../standards/16-security-gates.md) and
[pattern verification](../patterns/13-pattern-verification.md) adopted every
check that can produce evidence today. Most remaining checks need something that
does not exist yet: a service, a database, an event broker, a deployment, a load
environment, or a decision. Without a single list, those checks are easy to forget
when their trigger arrives, and the registries would silently keep saying "not yet".

## Where

| Artifact | Purpose |
|---|---|
| [config/follow-ups/triggers.json](../../config/follow-ups/triggers.json) | The triggers, in the order used below |
| `trigger` field in the six registries | The trigger of each deferred or not-yet-applicable entry; required by the registry validators |
| `scripts/follow-ups.py` | Generates the tables below; `--check` fails in CI when they are out of date |

## When

Read this record when one of these happens:

- the first service is added;
- a service declares a pattern in `architecture.json`;
- a service gains a database, events, remote calls, security or a cache;
- deployments, release artifacts or a load environment are introduced;
- a security vulnerability is fixed;
- SLOs are defined;
- a decision about a listed tool is due.

For each item under the trigger that just happened, adopt the check through the
[decision workflow](../decisions/README.md) where needed, move the registry entry to its
new state, and regenerate this record.

No service exists yet. Entries whose only verifiers would be a service's own tests are
`not-yet-applicable`, under the trigger of the service that will bring those tests
([DEC-013](../decisions/DEC-013-factory-rules.md#rules) K47).

## How

### Open follow-up decisions

| Item | Recorded in | Current state | Follow-up |
|---|---|---|---|
| Payload schema compatibility of AsyncAPI event contracts | [DEC-003](../decisions/DEC-003-architecture-fitness-functions.md), [DEC-011](../decisions/DEC-011-event-payload-checks.md) | Decided (DEC-011 Q2): payload changes that break the other side of a channel fail, classified by direction (`tools/asyncapi-diff/payload.cjs`); a changed `pattern` or another keyword fails as not provably compatible | Extend the rules when a contract uses a keyword they do not cover |
| Vulnerabilities without a fix, and MEDIUM or lower ones | [DEC-002](../decisions/DEC-002-vulnerability-and-api-compatibility-gates.md), [DEC-008](../decisions/DEC-008-security-quality-gates.md), [DEC-013](../decisions/DEC-013-factory-rules.md#rules) K33 | Decided (DEC-013 K33 Q3): CRITICAL fails even without a fix, unless an exception expiring within 90 days accepts it; HIGH without a fix, MEDIUM and lower are reported | Revisit when the gate proves too lenient |
| Restricted and reciprocal licenses | [DEC-008](../decisions/DEC-008-security-quality-gates.md), [DEC-013](../decisions/DEC-013-factory-rules.md#rules) K33 | Decided (DEC-013 K33 Q4): a package with only forbidden or strong copyleft (GPL without the Classpath exception) licenses fails; LGPL, Classpath-exception GPL, EPL and MPL are reported | Revisit if services are ever distributed to others |
| Coverage and mutation thresholds | [DEC-001](../decisions/DEC-001-principle-verification-tooling.md) | Decided per service; no service exists yet | A new service sets its thresholds in its `test-quality.json` with a decided record |
| Error Prone checks other than NullAway | [DEC-004](../decisions/DEC-004-standards-enforcement.md), [DEC-013](../decisions/DEC-013-factory-rules.md#rules) K22 | Decided (DEC-013 K22): Error Prone's default checks run in every service build, and `-Werror` makes every finding fail it | None; enabling further checks beyond the defaults needs a decision |
| Schema migration tool | [DEC-004](../decisions/DEC-004-standards-enforcement.md), [DEC-013](../decisions/DEC-013-factory-rules.md#rules) K23 | Decided (DEC-013 K23 Q1): every service with a relational database migrates with Flyway; Liquibase is rejected (`dependencies.rego`) | None |
| Release versioning | [DEC-004](../decisions/DEC-004-standards-enforcement.md), [DEC-013](../decisions/DEC-013-factory-rules.md#rules) K23 | Decided (DEC-013 K23 Q3): per-service SemVer from Conventional Commits, tagged `<service>-v<version>` (`config/commits/README.md`) | Implement with the first release pipeline (STD-DEP-01) |
| Owner approval | [DEC-004](../decisions/DEC-004-standards-enforcement.md) | Manual review; CODEOWNERS and branch protection are GitHub settings | Decide whether to add CODEOWNERS and require owner review |
| Designation conventions for code-level patterns | [DEC-005](../decisions/DEC-005-pattern-enforcement.md) | Factory, Builder, Strategy, Template Method, Facade, Decorator, Command, Value Object, Aggregate, Aggregate Root, CQRS, Branch by Abstraction and Optimistic Locking have no structural rule | Decide each convention (for example an annotation or naming rule) when a service declares the pattern, then add its ArchUnit rule |
| Pattern relationships with a requirement side | [DEC-005](../decisions/DEC-005-pattern-enforcement.md) | 39 of the 52 relationships cannot trigger from declarations: they are complementary, or one side is a requirement or operation such as Strong Consistency | Review them with the concrete operation, under the pattern conflict workflow |
| Consumer-driven contract testing | [DEC-005](../decisions/DEC-005-pattern-enforcement.md) | Not adopted: Pact, Spring Cloud Contract; openapi-diff and @asyncapi/diff gate breaking changes | Decide with the first service-to-service consumer |
| Dependency governance beyond banned libraries | [DEC-006](../decisions/DEC-006-architecture-tests.md), [DEC-013](../decisions/DEC-013-factory-rules.md#rules) K23 | Decided (DEC-013 K23 Q2): direct dependencies must belong to an approved group (`dependencies.rego`, ARCH-DEP-001); the approved BOM is decided (DEC-013 K11 Q4) | None; adding a group changes the list |
| Transaction propagation policy | [DEC-006](../decisions/DEC-006-architecture-tests.md), [DEC-013](../decisions/DEC-013-factory-rules.md#rules) K11 | Decided (Q5): only the default `REQUIRED` in production code, checked by `ARCH-TRANSACTIONS` | None; another propagation needs a decision |
| Base-image updates | [DEC-015](../decisions/DEC-015-base-image-updates.md) | Deferred: digest-pinned base images are updated by hand; the image gate (DEC-008) signals a needed update | Choose a tool (Dependabot recommended) before a service is deployed beyond the local machine |
| Tools not adopted for unselected architecture styles | [DEC-003](../decisions/DEC-003-architecture-fitness-functions.md) | Not adopted: jMolecules, Spring Modulith, SOA, reactive and batch tools | Revisit only if a service adopts one of those styles |

### Waiting for a trigger

<!-- generated:start (python3 scripts/follow-ups.py) -->

#### Summary

| Trigger | Principles | Architecture constraints | Architecture tests | Standards | Security gates | Patterns |
|---|---|---|---|---|---|---|
| [A decision adopts the rule or tool; nothing else blocks it](#decision) | 3 | 0 | 0 | 1 | 0 | 1 |
| [A service declares the pattern in architecture.json patterns (DEC-005)](#pattern-adoption) | 1 | 1 | 1 | 1 | 0 | 61 |
| [A service falls back to another behaviour when a dependency fails](#fallback) | 1 | 0 | 0 | 0 | 0 | 0 |
| [Services interact through contracts and cross-service workflows](#service-interaction) | 1 | 0 | 1 | 0 | 0 | 4 |
| [A service serves several tenants](#multi-tenancy) | 0 | 0 | 0 | 0 | 0 | 1 |
| [A service adds a cache](#cache) | 1 | 0 | 0 | 0 | 0 | 11 |
| [A service is an OpenID Connect client, such as a browser login](#identity-federation) | 0 | 0 | 0 | 1 | 0 | 0 |
| [An environment beyond this machine exists: a cluster, a GitOps controller, several environments or a log platform](#hosted-environment) | 4 | 0 | 0 | 3 | 0 | 0 |
| [A service runs in an environment where load, benchmarks, metrics and fault injection can run](#load-environment) | 13 | 0 | 0 | 2 | 0 | 2 |
| [Services are provisioned from templates, or delivery metrics are collected](#factory-templates) | 4 | 0 | 0 | 0 | 0 | 0 |
| [A security vulnerability in a service is fixed and needs a regression test](#security-fix) | 0 | 0 | 0 | 0 | 1 | 0 |
| **Total** | 28 | 1 | 2 | 8 | 1 | 80 |

<a id="decision"></a>

#### A decision adopts the rule or tool; nothing else blocks it

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `fundamental-engineering/design-by-contract` | not-yet-applicable | Design by Contract ([01-fundamental-engineering-principles.md](../../knowledge/principles/01-fundamental-engineering-principles.md)) | Preconditions, postconditions and invariants | Jakarta Validation; JUnit; jqwik. Property-based tests wait for a jqwik release that supports JUnit 6 (DEC-013 K11 Q7a; jqwik 1.10.2 targets JUnit Platform 1.14). |
| `data-engineering/consistency` | not-yet-applicable | Consistency ([04-data-engineering-principles.md](../../knowledge/principles/04-data-engineering-principles.md)) | Business invariants | jqwik; Testcontainers. Property-based invariant tests wait for a jqwik release that supports JUnit 6 (DEC-013 K11 Q7a). |
| `software-factory/human-accountability` | deferred | Human Accountability ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Mandatory approval and ownership | CODEOWNERS; branch protection. CODEOWNERS and branch protection are repository settings outside this check. |
| `STD-OBS-01` | deferred | OpenTelemetry ([07-observability-standards.md](../../knowledge/standards/07-observability-standards.md)) | Required spans, resource attributes and exporter config | OTel SDK in-memory exporter; collector config validation. Which spans, resource attributes and exporter settings are required is not decided. Trace propagation is checked as STD-OBS-02. |
| `domain-driven-design/domain-event` | deferred | Domain Event ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Require event envelope/schema and immutable payload policy; assert emitted event on valid transition | ArchUnit; JSON Schema validator; JUnit. The domain event envelope and immutable payload policy are not decided. Integration events are covered by the AsyncAPI checks. Emission on valid transitions needs tests. |

<a id="pattern-adoption"></a>

#### A service declares the pattern in architecture.json patterns (DEC-005)

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `distributed-systems/bulkhead-isolation` | not-yet-applicable | Bulkhead Isolation ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Resource isolation under concurrent workloads | Resilience4j; k6. A service declares the Bulkhead pattern; RES-007 then shows its limit. audit has one outbound dependency and no bulkhead. |
| `ARCH-019` | not-yet-applicable | Event-sourced capabilities treat the ordered event history as the source of truth, with append-only storage, optimistic concurrency and deterministic replay. |  | A service declares the pattern in architecture.json. |
| `ARCH-NAME-006` | deferred | Naming conventions ([06-architecture-tests.md](../architecture/06-architecture-tests.md)) | Domain events end with Event. | ArchUnit; Checkstyle. Domain events have no designation yet (DEC-005), and the pattern catalog's example PaymentCompleted has no suffix. Decide the designation and suffix when a service declares the Domain Event pattern (DEC-006). |
| `STD-REL-05` | not-yet-applicable | Concurrency limiting policies ([09-reliability-standards.md](../../knowledge/standards/09-reliability-standards.md)) | Max simultaneous operations and rejection/queue behavior | Resilience4j bulkhead + JUnit; k6. A service declares the Bulkhead pattern. The database pool limit is shown by RESOURCE-002. |
| `object-oriented/factory` | deferred | Factory ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Restrict construction of designated products to factory package; test supported and unknown product types | ArchUnit; JUnit. Which products only a factory may construct needs a designation convention, decided when a service adopts the pattern. Supported and unknown product types need tests. |
| `object-oriented/builder` | deferred | Builder ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Restrict direct construction where required; assert required fields, defaults and validation | ArchUnit; JUnit. Which types may be constructed only through a builder needs a designation convention, decided when a service adopts the pattern. Required fields, defaults and validation need tests. |
| `object-oriented/strategy` | deferred | Strategy ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Require implementations of strategy interface; test selection and common behavioral contract | ArchUnit; JU parameterized tests. Which interfaces are strategies needs a designation convention, decided when a service adopts the pattern. Selection and the shared behavioral contract need parameterized tests. |
| `object-oriented/template-method` | deferred | Template Method ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Require declared base class and final template method if policy requires; assert step order and failure paths | ArchUnit; JUnit. Whether template methods must be final needs a designation convention, decided when a service adopts the pattern. Step order and failure paths need tests. |
| `object-oriented/facade` | deferred | Facade ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Restrict client dependencies to facade; assert orchestration contract | ArchUnit; JUnit. Which clients must depend only on a facade needs a designation convention, decided when a service adopts the pattern. The orchestration contract needs tests. |
| `object-oriented/decorator` | deferred | Decorator ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Require shared interface and delegate; assert delegation and added behavior | ArchUnit; JUnit; Mockito. Which types are decorators of which interface needs a designation convention, decided when a service adopts the pattern. Delegation and added behavior need tests. |
| `object-oriented/proxy` | not-yet-applicable | Proxy ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Assert expected AOP proxy/advisor and actual interception; exercise calls through proxy, including rollback | Spring context tests; JUnit. A service relies on a Spring AOP proxy, for example `@Transactional`. Context tests call through the proxy and assert the advisor, interception and rollback. |
| `object-oriented/observer` | not-yet-applicable | Observer ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Publish event; assert registered listener receives expected event and handles failures according to policy | JUnit; Spring application-event tests. A service publishes application events. Tests publish an event and assert that registered listeners receive it and handle failures according to policy. |
| `object-oriented/chain-of-responsibility` | not-yet-applicable | Chain of Responsibility ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Assert handler order, short-circuit and continuation behavior | JUnit; MockMvc. A service defines a handler chain, such as a security filter chain. Tests, with MockMvc for HTTP, assert handler order, short-circuit and continuation. |
| `object-oriented/command` | deferred | Command ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Require command type/handler convention; assert routing, validation and effects | ArchUnit; JUnit. The command and handler convention needs a designation convention, decided when a service adopts the pattern. Routing, validation and effects need tests. |
| `object-oriented/state` | not-yet-applicable | State ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Assert allowed and forbidden state transitions using explicit transition table | JU parameterized tests; jqwik. A service declares the State pattern. |
| `application/specification` | not-yet-applicable | Specification ([02-application-design-patterns.md](../../knowledge/patterns/02-application-design-patterns.md)) | Assert composable predicates and expected query results against fixtures | JUnit; Testcontainers. A service declares the pattern in architecture.json. |
| `application/cqrs` | deferred | CQRS ([02-application-design-patterns.md](../../knowledge/patterns/02-application-design-patterns.md)) | Separate command/query interfaces; prohibit writes through query paths using read-only DB credentials where feasible; assert projection behavior | ArchUnit; Testcontainers; JUnit. A service declares the pattern in architecture.json. |
| `application/pipeline` | not-yet-applicable | Pipeline ([02-application-design-patterns.md](../../knowledge/patterns/02-application-design-patterns.md)) | Assert stage order, transformation contracts and failure/short-circuit behavior | JUnit; Mockito. A service processes data through stages. Tests assert stage order, transformation contracts and short-circuit on failure. |
| `domain-driven-design/entity` | not-yet-applicable | Entity ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Assert identity semantics and domain invariants across state changes | JUnit; jqwik. A service declares the Entity pattern. |
| `domain-driven-design/value-object` | deferred | Value Object ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Require immutable fields/defensive copies by policy; assert value equality and invalid-value rejection | ArchUnit; JUnit; EqualsVerifier where appropriate. The immutability policy for value objects (records, defensive copies) needs a designation convention, decided when a service adopts the pattern. Value equality and invalid-value rejection need tests, with EqualsVerifier where appropriate. |
| `domain-driven-design/aggregate` | deferred | Aggregate ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Restrict mutation to root API; assert cross-member invariants and atomic persistence | ArchUnit; JUnit; Testcontainers. Which types are aggregate members, so that only the root mutates them, needs a designation convention, decided when a service adopts the pattern. Cross-member invariants and atomic persistence need tests. |
| `domain-driven-design/aggregate-root` | deferred | Aggregate Root ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Restrict external access to internal members and repository exposure to root; test invariants | ArchUnit; JUnit. Which types are aggregate roots, and that repositories expose only roots, needs a designation convention, decided when a service adopts the pattern. Invariants need tests. |
| `persistence/atomic-update` | not-yet-applicable | Atomic Update ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Assert concurrent updates preserve totals/invariants; inspect affected-row counts | JUnit; TC PostgreSQL; database constraints. A service declares the pattern in architecture.json. |
| `persistence/upsert` | not-yet-applicable | Upsert ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Assert repeated and concurrent inserts follow declared conflict policy | TC PostgreSQL; UNIQUE constraints. A service declares the pattern in architecture.json. |
| `persistence/soft-delete` | not-yet-applicable | Soft Delete ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Require deletion marker; assert deleted records excluded from all designated read paths | ArchUnit; Testcontainers; SQL migration checks. A service declares the pattern in architecture.json. |
| `persistence/batch-processing` | not-yet-applicable | Batch Processing ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Assert configured batch size, SQL execution counts and partial-failure policy | JUnit; Testcontainers; datasource-proxy. A service declares the pattern in architecture.json. |
| `persistence/read-replica` | not-yet-applicable | Read Replica ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Validate routing configuration and replica read-only policy; assert routing and declared lag behavior | Open Policy Agent/Conftest; integration tests with replicated DB. A service declares the pattern in architecture.json. |
| `persistence/sharding` | not-yet-applicable | Sharding ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Assert routing function, shard ownership and cross-shard restrictions; load balance requires operational evidence | JUnit; Testcontainers; Open Policy Agent/Conftest. A service declares the pattern in architecture.json. |
| `distributed-transaction/saga-choreography` | not-yet-applicable | Saga Choreography ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert event contracts, correlated state transitions and compensation on each declared failure path | AsyncAPI validator; TC Kafka; JUnit. A service declares the Saga Choreography pattern in architecture.json. |
| `distributed-transaction/saga-orchestration` | not-yet-applicable | Saga Orchestration ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert transition graph, compensations, retry and restart/recovery behavior | JUnit; Testcontainers; workflow engine test harness if used. A service declares the Saga Orchestration pattern in architecture.json. |
| `distributed-transaction/two-phase-commit-2pc` | not-yet-applicable | Two-Phase Commit (2PC) ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Inject prepare/commit failures and assert recovery decisions and resource outcomes | XA transaction-manager integration tests; XA-capable resources. A service declares the Two-Phase Commit (2PC) pattern in architecture.json. |
| `distributed-transaction/compensating-transaction` | not-yet-applicable | Compensating Transaction ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert semantic reversal of completed steps, repeated compensation safety and failure recovery | JUnit; Testcontainers. A service declares the Compensating Transaction pattern in architecture.json. |
| `distributed-transaction/event-sourcing` | not-yet-applicable | Event Sourcing ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert replay reproduces aggregate state, expected stream version and append-only permissions | JUnit; jqwik; Testcontainers. A service declares the Event Sourcing pattern in architecture.json. |
| `messaging/publish-subscribe` | not-yet-applicable | Publish–Subscribe ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert each independent subscriber group receives event; validate message contract | TC Kafka/RabbitMQ; AsyncAPI validator. A service declares the Publish–Subscribe pattern in architecture.json. |
| `messaging/competing-consumers` | not-yet-applicable | Competing Consumers ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert group/queue assignment and distribution under controlled setup; verify duplicate-safe effects | TC Kafka/RabbitMQ; JUnit. A service declares the Competing Consumers pattern in architecture.json. |
| `messaging/producer-consumer` | not-yet-applicable | Producer–Consumer ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Restrict direct producer-to-consumer dependencies; assert contract and delivery | ArchUnit; TC broker; JUnit. A service declares the Producer–Consumer pattern in architecture.json. |
| `messaging/request-reply` | not-yet-applicable | Request–Reply ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert correlation ID, reply routing, timeout and unmatched-response behavior | TC broker; JUnit. A service declares the Request–Reply pattern in architecture.json. |
| `messaging/message-router` | not-yet-applicable | Message Router ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert routing table and default/unmatched branch | JU parameterized tests; Spring Integration test support. A service declares the Message Router pattern in architecture.json. |
| `messaging/message-filter` | not-yet-applicable | Message Filter ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert accepted/rejected fixtures and no downstream action for filtered input | JUnit; Spring Integration test support. A service declares the Message Filter pattern in architecture.json. |
| `messaging/message-translator` | not-yet-applicable | Message Translator ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert source-to-target mapping and schema validity | JUnit; JSON Schema validator; MapStruct. A service declares the Message Translator pattern in architecture.json. |
| `messaging/message-enricher` | not-yet-applicable | Message Enricher ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert required enriched fields and dependency failure policy | JUnit; WireMock. A service declares the Message Enricher pattern in architecture.json. |
| `messaging/splitter` | not-yet-applicable | Splitter ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert output cardinality, correlation IDs and content preservation | JUnit. A service declares the Splitter pattern in architecture.json. |
| `messaging/aggregator` | not-yet-applicable | Aggregator ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert grouping, completion condition, duplicate and missing-part behavior | JUnit; Testcontainers. A service declares the Aggregator pattern in architecture.json. |
| `messaging/retry-topic` | not-yet-applicable | Retry Topic ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert retry destination, attempt count and terminal routing; verify explicit ordering policy | TC Kafka; JUnit. A service declares the Retry Topic pattern in architecture.json. |
| `messaging/claim-check` | not-yet-applicable | Claim Check ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert reference retrieval, integrity, missing payload and cleanup behavior | TC storage/broker; JUnit. A service declares the Claim Check pattern in architecture.json. |
| `messaging/fan-out` | not-yet-applicable | Fan-out ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert each declared destination receives expected message | TC broker; JUnit. A service declares the Fan-out pattern in architecture.json. |
| `messaging/fan-in` | not-yet-applicable | Fan-in ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert events from every declared input converge; verify correlation/deduplication policy | TC broker; JUnit. A service declares the Fan-in pattern in architecture.json. |
| `resilience/exponential-backoff` | not-yet-applicable | Exponential Backoff ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert delay sequence and maximum delay without real sleeping | JUnit; injected clock/scheduler. A service uses the pattern. Tests with an injected clock assert the delay sequence and maximum delay (PAT-034). |
| `resilience/jitter` | not-yet-applicable | Jitter ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert delay bounds and seeded output; not proof of fleet-wide randomness | JUnit; seeded RNG or injected random source. A service uses the pattern. Tests with a seeded random source assert delay bounds (PAT-035). |
| `resilience/bulkhead` | not-yet-applicable | Bulkhead ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Hold permits and assert excess work rejected/queued; verify separate pools or semaphores | JUnit; Resilience4j; latches. A service uses the pattern. Tests holding permits assert that excess work is rejected or queued (PAT-019, PAT-037, PAT-048). |
| `resilience/concurrency-limiter` | not-yet-applicable | Concurrency Limiter ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert maximum in-flight work, rejection and permit release after exceptions | JUnit; latches; Semaphore/Resilience4j. A service declares the pattern in architecture.json. |
| `resilience/fallback` | not-yet-applicable | Fallback ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert declared alternative result only for permitted failures; no false-success response | JUnit; WireMock. A service uses the pattern. Tests assert the alternative result only for permitted failures, with no false success (PAT-028). |
| `resilience/backpressure` | not-yet-applicable | Backpressure ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert demand or bounded queue, pause/resume and overflow policy | Reactor Test StepVerifier; JUnit; TC Kafka. A service declares the Backpressure pattern in architecture.json. |
| `resilience/load-shedding` | not-yet-applicable | Load Shedding ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Saturate admission capacity and assert 429/503 and bounded outstanding work | MockMvc/WebTestClient; JUnit; latches. A service declares the pattern in architecture.json. |
| `resilience/graceful-degradation` | not-yet-applicable | Graceful Degradation ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Disable dependency and assert essential operations continue with explicit degraded behavior | JUnit; WireMock; Toxiproxy. A service uses the pattern. Tests disable a dependency and assert that essential operations continue with explicit degraded behavior. |
| `microservice/api-gateway` | not-yet-applicable | API Gateway ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Validate route/auth policy and assert forwarding, rejection and headers | Open Policy Agent/Conftest; route config tests; WireMock. A service uses the pattern. Route and authorization policies are validated, and forwarding, rejection and headers tested. |
| `microservice/service-discovery` | not-yet-applicable | Service Discovery ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Validate service references and assert DNS/service resolution in test cluster | Kubernetes schema validator (kubeconform); Open Policy Agent/Conftest; cluster integration tests. A service uses the pattern. kubeconform and policies validate service references; cluster tests assert resolution (PAT-052). |
| `microservice/client-side-load-balancing` | not-yet-applicable | Client-Side Load Balancing ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Assert eligible instance selection under controlled instance list and failure policy | JUnit; Spring Cloud LoadBalancer tests. A service uses the pattern. Tests assert instance selection for a controlled instance list and the failure policy. |
| `microservice/sidecar` | not-yet-applicable | Sidecar ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Require declared sidecar container/configuration and assert startup/connectivity | kubeconform; Open Policy Agent/Conftest; cluster integration tests. A service uses the pattern. Manifests declare the sidecar; cluster tests assert startup and connectivity. |
| `microservice/ambassador` | not-yet-applicable | Ambassador ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Enforce proxy configuration and egress restrictions; assert traffic uses proxy | Open Policy Agent/Conftest; cluster integration tests. A service uses the pattern. Policies enforce proxy and egress configuration; cluster tests assert traffic uses the proxy. |
| `microservice/branch-by-abstraction` | deferred | Branch by Abstraction ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Require shared abstraction; prohibit direct old/new implementation dependencies; test both branches | ArchUnit; JUnit. The shared abstraction, and the ban on direct dependencies on the old and new implementations, needs a designation convention, decided when a service adopts the pattern. Both branches need tests. |
| `microservice/leader-election` | not-yet-applicable | Leader Election ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Assert single active leader under tested lease scenarios and failover; test fencing where required | TC/cluster integration tests; JUnit. A service uses the pattern. Cluster tests assert a single leader under tested lease scenarios, failover and fencing. |
| `security-observability/abac` | not-yet-applicable | ABAC ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert subject/resource/context policy matrix including default denial | Spring Security Test; OPA tests; JUnit. A service declares attribute-based access control. audit decides by role only. |
| `security-observability/token-relay` | not-yet-applicable | Token Relay ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert intended downstream token forwarding and no forwarding to untrusted destinations | WireMock; Spring Security integration tests. A service declares the pattern in architecture.json. |
| `security-observability/token-exchange` | not-yet-applicable | Token Exchange ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert exchange parameters, target audience, scopes and failure behavior | WireMock; integration tests with authorization server. A service declares the pattern in architecture.json. |

<a id="fallback"></a>

#### A service falls back to another behaviour when a dependency fails

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `distributed-systems/graceful-degradation` | not-yet-applicable | Graceful Degradation ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Fallback behavior | WireMock; Toxiproxy. A service falls back when a dependency fails; RES-009 then shows it. audit retries and reports instead. |

<a id="service-interaction"></a>

#### Services interact through contracts and cross-service workflows

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `distributed-systems/distributed-transaction-management` | not-yet-applicable | Distributed Transaction Management ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Compensation and state transitions | JUnit; Testcontainers; TLA+ |
| `ARCH-MS-006` | not-yet-applicable | Microservices ([06-architecture-tests.md](../architecture/06-architecture-tests.md)) | Distributed operations follow approved consistency patterns. | Pact; Spring Cloud Contract; Testcontainers; Maven Enforcer; OPA/Conftest. Services run distributed operations: tests show the selected consistency pattern; services declare their patterns in architecture.json (DEC-005). |
| `microservice/backend-for-frontend-bff` | not-yet-applicable | Backend for Frontend (BFF) ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Enforce client-specific interface boundaries and response contracts | ArchUnit; Pact/OpenAPI tests. A service uses the pattern. Client-specific boundaries and response contracts are checked with ArchUnit and contract tests. |
| `microservice/api-composition` | not-yet-applicable | API Composition ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Assert aggregation, timeout and partial-failure semantics | JUnit; WireMock; contract tests. A service uses the pattern. Tests assert aggregation, timeout and partial-failure semantics. |
| `microservice/strangler-fig` | not-yet-applicable | Strangler Fig ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Assert old/new routing rules and contract compatibility; migration completion is not automatically proven | Open Policy Agent/Conftest; route tests; Pact. A service uses the pattern. Route tests and contract checks assert old and new routing; migration completion needs review. |
| `microservice/consumer-driven-contract` | not-yet-applicable | Consumer-Driven Contract ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Verify provider against published consumer expectations; gate deployments on verified versions | Pact or Spring Cloud Contract. A service uses the pattern. Pact or Spring Cloud Contract verifies providers against consumer expectations (not adopted, DEC-005). openapi-diff and @asyncapi/diff already gate breaking changes. |

<a id="multi-tenancy"></a>

#### A service serves several tenants

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `security-observability/tenant-isolation` | not-yet-applicable | Tenant Isolation ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert cross-tenant access denied for read/write/query paths; test RLS under non-bypass role if used | TC PostgreSQL; Spring Security Test; ArchUnit. A service uses the pattern. Testcontainers and Spring Security tests assert cross-tenant denial for every read, write and query path. |

<a id="cache"></a>

#### A service adds a cache

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `performance-and-scalability/cache-strategically` | not-yet-applicable | Cache Strategically ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Cache hit rate, expiration and invalidation | JUnit; Micrometer; Testcontainers |
| `caching/cache-aside` | not-yet-applicable | Cache-Aside ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert hit bypasses DB; miss loads and populates cache; test invalidation | JUnit; Mockito; TC Redis. A service uses the pattern. Tests assert that a hit bypasses the store, a miss loads and populates, and invalidation (PAT-004, PAT-038, PAT-039, PAT-051). |
| `caching/read-through` | not-yet-applicable | Read-Through ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert loader ownership and miss behavior via cache API | JUnit; Caffeine LoadingCache tests. A service uses the pattern. Tests assert loader ownership and miss behavior through the cache API (PAT-004). |
| `caching/write-through` | not-yet-applicable | Write-Through ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert synchronous write completion and declared failure/consistency policy | JUnit; TC Redis + DB. A service uses the pattern. Tests assert synchronous write completion and the consistency policy (PAT-001). |
| `caching/write-behind` | not-yet-applicable | Write-Behind ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert deferred persistence, durable queue/recovery if required, flush and failure policy | JUnit; Testcontainers. A service uses the pattern. Tests assert deferred persistence, flush, recovery and failure policy (PAT-001, PAT-006). |
| `caching/refresh-ahead` | not-yet-applicable | Refresh-Ahead ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert proactive refresh before expiry even without reads; distinguish from access-triggered refresh | JUnit; injected scheduler/clock. A service uses the pattern. Tests with an injected scheduler assert refresh before expiry without reads. |
| `caching/stale-while-revalidate` | not-yet-applicable | Stale-While-Revalidate ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert stale value served while refresh runs and replacement on success | JUnit; Caffeine fake Ticker; controlled executor. A service uses the pattern. Tests with a fake ticker assert stale values served while refresh runs (PAT-007). |
| `caching/multi-level-cache` | not-yet-applicable | Multi-Level Cache ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert L1→L2→source lookup, promotion and cross-instance invalidation | JUnit; TC Redis. A service uses the pattern. Tests assert L1, L2 and source lookup, promotion and cross-instance invalidation (PAT-023). |
| `caching/cache-invalidation` | not-yet-applicable | Cache Invalidation ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert mutation invalidates/updates relevant keys; include transaction rollback and races | JUnit; Testcontainers. A service uses the pattern. Tests assert that mutations invalidate the relevant keys, including rollback and races (PAT-023). |
| `caching/singleflight` | not-yet-applicable | Singleflight ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert concurrent misses for same key trigger one load within declared local/distributed scope | JUnit; latches; Caffeine/Redis tests. A service uses the pattern. Tests with latches assert one load for concurrent misses on the same key (PAT-038). |
| `caching/negative-caching` | not-yet-applicable | Negative Caching ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert missing result cached for configured TTL; verify creation invalidates negative entry | JUnit; fake clock/Ticker. A service uses the pattern. Tests with a fake clock assert the TTL of missing results and invalidation on creation. |
| `caching/ttl-jitter` | not-yet-applicable | TTL Jitter ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert TTL bounds and reproducible variation | JUnit; seeded RNG. A service uses the pattern. Tests with a seeded random source assert TTL bounds (PAT-039). |

<a id="identity-federation"></a>

#### A service is an OpenID Connect client, such as a browser login

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `STD-SEC-04` | not-yet-applicable | OpenID Connect ([04-security-standards.md](../../knowledge/standards/04-security-standards.md)) | Verify discovery, ID token validation, nonce/state for applicable flows | OpenID Foundation conformance suite; integration tests. A service is an OpenID Connect client. Its discovery, ID token and flow tests are listed here as verifiers. |

<a id="hosted-environment"></a>

#### An environment beyond this machine exists: a cluster, a GitOps controller, several environments or a log platform

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `data-engineering/auditability` | not-yet-applicable | Auditability ([04-data-engineering-principles.md](../../knowledge/principles/04-data-engineering-principles.md)) | Required audit records exist | JUnit; Testcontainers. Interim policy (DEC-013 K11 Q13f): audit events are kept 1 year by the log platform; verifiable once a deployment ships logs. |
| `devops-and-delivery/gitops` | not-yet-applicable | GitOps ([10-devops-and-delivery-principles.md](../../knowledge/principles/10-devops-and-delivery-principles.md)) | Desired-state drift | Argo CD; Flux |
| `devops-and-delivery/progressive-delivery` | not-yet-applicable | Progressive Delivery ([10-devops-and-delivery-principles.md](../../knowledge/principles/10-devops-and-delivery-principles.md)) | Canary promotion conditions | Argo Rollouts; Flagger |
| `devops-and-delivery/environment-parity` | not-yet-applicable | Environment Parity ([10-devops-and-delivery-principles.md](../../knowledge/principles/10-devops-and-delivery-principles.md)) | Environment configuration differences | Helm; Conftest; configuration diff. There is one environment: the throwaway test stack and the deployment use the same Compose file and image digest (DEC-013 K28 Q3). |
| `STD-CFG-01` | not-yet-applicable | Twelve-Factor App ([10-configuration-standards.md](../../knowledge/standards/10-configuration-standards.md)) | Verify selected config, statelessness and artifact rules; not full certification | OPA; ArchUnit; CI scripts. Deployment pipelines exist: checks for build/release/run separation, statelessness and disposability. |
| `STD-DEP-04` | not-yet-applicable | Infrastructure as Code ([11-build-and-deployment-standards.md](../../knowledge/standards/11-build-and-deployment-standards.md)) | Syntax/schema, planned changes and selected policy checks | terraform validate/plan; Checkov; kubeconform. Infrastructure definitions exist: validation, planned-change review and policy checks. |
| `STD-DEP-05` | not-yet-applicable | GitOps conventions ([11-build-and-deployment-standards.md](../../knowledge/standards/11-build-and-deployment-standards.md)) | Declared vs observed state; approved deployment source | Argo CD diff/sync status; OPA. A GitOps controller manages deployments: declared versus observed state checks. |

<a id="load-environment"></a>

#### A service runs in an environment where load, benchmarks, metrics and fault injection can run

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `data-engineering/query-efficiency` | not-yet-applicable | Query Efficiency ([04-data-engineering-principles.md](../../knowledge/principles/04-data-engineering-principles.md)) | Execution plans and query costs | PostgreSQL EXPLAIN; pg_stat_statements |
| `data-engineering/short-transactions` | not-yet-applicable | Short Transactions ([04-data-engineering-principles.md](../../knowledge/principles/04-data-engineering-principles.md)) | Transaction duration thresholds | Micrometer; PostgreSQL monitoring |
| `distributed-systems/backpressure` | not-yet-applicable | Backpressure ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Bounded acceptance of incoming work | k6; Reactor Test |
| `distributed-systems/failure-isolation` | not-yet-applicable | Failure Isolation ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Failure propagation | Chaos Mesh; Toxiproxy |
| `performance-and-scalability/measure-before-optimizing` | not-yet-applicable | Measure Before Optimizing ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Benchmark and profiling evidence | JMH; Java Flight Recorder |
| `performance-and-scalability/bounded-resource-usage` | not-yet-applicable | Bounded Resource Usage ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Thread, connection, memory and queue limits | Conftest; Semgrep; k6 |
| `performance-and-scalability/capacity-awareness` | not-yet-applicable | Capacity Awareness ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Maximum sustainable workload under test | k6; Gatling |
| `performance-and-scalability/horizontal-scalability` | not-yet-applicable | Horizontal Scalability ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Throughput across replica counts | k6; Kubernetes integration tests |
| `performance-and-scalability/load-shedding` | not-yet-applicable | Load Shedding ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Rejection behavior during overload | k6; Gatling |
| `performance-and-scalability/avoid-hotspots` | not-yet-applicable | Avoid Hotspots ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Workload distribution | k6; Kafka metrics; Redis metrics |
| `performance-and-scalability/tail-latency-awareness` | not-yet-applicable | Tail Latency Awareness ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | p95 and p99 thresholds | k6; Prometheus |
| `performance-and-scalability/performance-regression-prevention` | not-yet-applicable | Performance Regression Prevention ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Performance against baseline | JMH; k6; Gatling |
| `observability/actionable-metrics` | not-yet-applicable | Actionable Metrics ([09-observability-principles.md](../../knowledge/principles/09-observability-principles.md)) | Required metric presence | Micrometer; Prometheus |
| `STD-TEST-06` | not-yet-applicable | Performance testing ([08-testing-standards.md](../../knowledge/standards/08-testing-standards.md)) | Thresholds for p95/p99, throughput and errors on fixed workload | k6; Gatling; JMeter. A load environment exists: k6 scripts with thresholds under performance/ (config/k6/README.md). |
| `STD-REL-06` | not-yet-applicable | Backpressure policies ([09-reliability-standards.md](../../knowledge/standards/09-reliability-standards.md)) | Demand/queue bounds and overload behavior | Reactor StepVerifier; bounded executor tests. A service queues work under load: bounded queue and overload tests. |
| `security-observability/red-method` | not-yet-applicable | RED Method ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert request rate/error/duration instruments and recording/alert rules using synthetic samples | Micrometer SimpleMeterRegistry; promtool test rules. A service uses the pattern. Micrometer tests assert rate, error and duration instruments; promtool tests the rules. |
| `security-observability/use-method` | not-yet-applicable | USE Method ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert utilization/saturation/error metric presence and rules; production coverage needs review | Micrometer; promtool test rules. A service uses the pattern. Micrometer tests assert utilization, saturation and error metrics; promtool tests the rules. |

<a id="factory-templates"></a>

#### Services are provisioned from templates, or delivery metrics are collected

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `software-factory/reusability` | deferred | Reusability ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Approved reusable components | Maven Dependency Plugin; ArchUnit. No approved-component rules are adopted. |
| `software-factory/self-service` | not-yet-applicable | Self-Service ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Automated provisioning workflows | Backstage Scaffolder; template tests |
| `software-factory/golden-path` | not-yet-applicable | Golden Path ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Approved project structures | Cookiecutter; Copier; OpenRewrite |
| `software-factory/continuous-improvement` | not-yet-applicable | Continuous Improvement ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Engineering performance indicators | DORA metrics; CI reports |

<a id="security-fix"></a>

#### A security vulnerability in a service is fixed and needs a regression test

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `SEC-20` | not-yet-applicable | Security regression ([16-security-gates.md](../standards/16-security-gates.md)) | Previously fixed vulnerability reproduced | JUnit; Testcontainers. The first security fix: its regression test is tagged with the vulnerability ID and the rule is added to this catalog (DEC-008 Q8). |

#### Running without a gate

These checks run and report, but no threshold makes them fail.

| ID | Principle, constraint, test, standard, gate or pattern | Verify | Tools and remaining scope |
|---|---|---|---|
| `fundamental-engineering/dry` | DRY ([01-fundamental-engineering-principles.md](../../knowledge/principles/01-fundamental-engineering-principles.md)) | Code duplication | PMD CPD; SonarQube. Whether similar code represents the same business knowledge. SonarQube also measures duplication, but whether its server Quality Gate fails on it depends on that gate's conditions. |
| `testing/test-behavior-not-implementation` | Test Behavior, Not Implementation ([08-testing-principles.md](../../knowledge/principles/08-testing-principles.md)) | Behavioral assertions and restricted mocking patterns | PIT; ArchUnit. Mocking patterns are not restricted. |
| `testing/regression-prevention` | Regression Prevention ([08-testing-principles.md](../../knowledge/principles/08-testing-principles.md)) | Previously specified behavior remains correct | JUnit; PIT. Report-only unless a service decides thresholds (DEC-001). |
| `STD-TEST-08` | Code coverage requirements ([08-testing-standards.md](../../knowledge/standards/08-testing-standards.md)) | Enforce line/branch thresholds; mutation score if selected | JaCoCo check; PIT (optional mutation testing). No factory-wide threshold is decided (DEC-001); a service may set one through a decided record. |
| `STD-REL-09` | RPO and RTO ([09-reliability-standards.md](../../knowledge/standards/09-reliability-standards.md)) | Measure data loss and restoration duration | Automated backup/restore and failover drills. Each restore drill reports the recovery point (the backup's age) and the restore time of a delivery backup; no limit is set for the local stack. PRD-003 AC-019 sets one for a hosted environment. |

<!-- generated:end -->

## Trade-offs

A generated list cannot drift from the registries and costs nothing to keep current.
Grouping by trigger shows what becomes possible after each milestone, but a trigger is a
coarse signal: an entry may need several things at once, and its candidate tools are
options from the supplied catalogs, not adopted choices.

## Anti-patterns

- Leaving an entry `not-yet-applicable` after its trigger has happened.
- Treating a candidate tool listed here as adopted, without a decision.
- Editing the generated tables by hand instead of the registries.
- Marking an entry `enforced` from a fixture alone, before a service exercises it.

## Verification

- `python3 scripts/follow-ups.py --check` fails when the generated tables do not match
  the registries. It runs in CI.
- `python3 scripts/check-principles.py` and
  `python3 scripts/check-architecture-registry.py` require a known `trigger` on every
  deferred and not-yet-applicable entry.
- When a trigger happens, review its group and record the outcome for each entry: a new
  state, a decision, or a reason it still cannot apply.
