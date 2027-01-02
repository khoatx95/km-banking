# Engineering decisions

## What

Record user decisions about applicable
[principle conflicts](../principles/12-principle-conflicts.md),
[pattern relationships](../patterns/12-pattern-conflicts.md), and
[standards relationships](../standards/13-standard-conflicts.md) here. Existing
architecture documents remain standards; this directory tracks newly encountered
trade-offs and explicit exceptions without retrospectively inventing approvals.

## Why

Decision records preserve why a trade-off was chosen and who authorized it, so later work can reuse the outcome without inventing approval or repeatedly asking the same question.

## Where

Store actual decisions as `DEC-NNN-short-title.md` files in this directory and link them from the index.

### Decision index

When a concrete choice arises, create `DEC-NNN-short-title.md` using the next
unused number and add a row below. A single record may reference several conflict
IDs. Update both the record and index when its status changes.

Use `PC-NNN` for principle conflicts, `PAT-NNN` for pattern relationships, and
`STC-NNN` for standards relationships. A record may reference multiple catalogs
when one choice affects principles, patterns, and standards. Complementary
relationships do not require a record unless there is an actual unresolved
choice. Record scope precisely enough to distinguish operations, resources,
schemas, contracts, or profiles within the same service.

| Decision | Conflict IDs | Scope | Status |
|---|---|---|---|
| [DEC-001](DEC-001-principle-verification-tooling.md) Deterministic verification tooling for engineering principles | STC-001, STC-056, STC-061 | Repository verification tooling and Java applications under `services/` | decided |
| [DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md) Vulnerability severity gate and API breaking-change gate | none (threshold choice) | Repository CI for services under `services/` | decided |
| [DEC-003](DEC-003-architecture-fitness-functions.md) Architecture fitness functions | STC-050, STC-051, STC-062 | Architecture checks for services under `services/` | decided |
| [DEC-004](DEC-004-standards-enforcement.md) Deterministic enforcement of engineering standards | STC-029, STC-057, STC-061 | Repository CI, Markdown documentation, and services under `services/` | decided |
| [DEC-005](DEC-005-pattern-enforcement.md) Deterministic verification of engineering patterns | PAT-043, PAT-047, PAT-001–PAT-052 | ArchUnit, Conftest and Semgrep checks for services under `services/` | decided |
| [DEC-006](DEC-006-architecture-tests.md) Architecture test catalog for Spring Boot services | none | ArchUnit, Conftest and Enforcer checks for services under `services/` | decided |
| [DEC-007](DEC-007-integration-tests.md) Integration test verification for Spring Boot services | PC-048, PC-050, PC-051, STC-055 | Integration tests, their evidence gate and CI for services under `services/` | decided |
| [DEC-008](DEC-008-security-quality-gates.md) Security quality gates for Spring Boot services | PC-041, PC-051, STC-059, STC-061 | Security tests, static security rules, vulnerability and license thresholds for services under `services/` | decided |
| [DEC-009](DEC-009-local-verification-hooks.md) Local verification in Git hooks instead of GitHub CI | STC-042, PC-048 | Git hooks, GitHub workflows and the registry definition of `enforced` for the whole repository; amended 2026-12-24: no pre-commit hook, CI on every pushed branch; amended 2027-01-01: the long jobs run for pull requests to `dev` and `main`, which accept only pull requests with passing checks | decided |
| [DEC-010](DEC-010-event-contracts-and-broker.md) Event contracts and the local Kafka broker | STC-008 | CloudEvents with JSON Schema in AsyncAPI, channel and event names, the unauthenticated local Kafka broker | decided |
| [DEC-011](DEC-011-event-payload-checks.md) Event payload validation and payload compatibility checks | STC-034, STC-008 | Runtime validation of event payloads against the AsyncAPI schema; a direction-aware payload compatibility gate | decided |
| [DEC-012](DEC-012-verification-warning-mode.md) Verification in warning mode | none (exception to DEC-009 and the gates) | Git hooks, CI workflows and local delivery: failures become warnings, secret scan included, until revoked; no history of results (amended 2026-12-16); revoked 2026-12-24: mode is `block` again; commit baseline moved to `58f6866` 2026-12-28 | decided |
| [DEC-013](DEC-013-factory-rules.md) Factory rules | none | Rules K1 to K47, cited by policies, registries, scripts and documents | decided |
| [DEC-014](DEC-014-prd-immutability-and-decision-renumbering.md) PRD capability policies, approved PRD immutability, and sequential decision numbering | none | Repository PRD verification (`STD-DOC-09`), approved PRD immutability, and sequential `DEC-001..DEC-NNN` numbering | decided |
| [DEC-015](DEC-015-base-image-updates.md) Keeping digest-pinned base images up to date | PC-062 | Repository GitHub configuration and service Dockerfiles: deferred: no update tool; digests updated by hand | decided |
| [DEC-016](DEC-016-onboarding-service-architecture.md) Onboarding service architecture | PAT-003, PAT-009, PAT-029, PAT-032, PAT-050, PC-009, PC-015 | Digital onboarding: own state machine, Kafka and REST, one `integration` service; learning providers and test data only | decided |
| [DEC-017](DEC-017-onboarding-data-protection.md) Onboarding data protection and retention | STC-018, STC-019, STC-026, PC-022, PC-024, PC-046, PC-059, PAT-015 | Digital onboarding: authenticated Kafka, envelope encryption, 5-year records; local stack only | decided |
| [DEC-018](DEC-018-architecture-documents-for-prds.md) Architecture documents for PRDs and their immutability after approval | none | One architecture document per PRD under `docs/architecture/` (`STD-DOC-10`), locked after approval like a PRD | decided |
| [DEC-019](DEC-019-onboarding-platform-choices.md) Onboarding platform choices | PC-041, PC-042, PC-043, PC-065, STC-026, STC-047, STC-048, STC-064, PAT-030 | Digital onboarding: Keycloak for staff and service tokens, Debezium relay, audit signatures in a volume, restart on a new device, backups for 35 days | decided |
| [DEC-020](DEC-020-onboarding-key-service.md) Software key service of the local stack | none (product choice) | `audit` signatures and, later, the wrapping keys of `document` in the local stack: OpenBao Transit | decided |
| [DEC-021](DEC-021-platform-implementation-choices.md) Implementation choices of the local platform | none | Images, listeners, certificates, database TLS, key service access and the relay of the local stack | decided |
| [DEC-022](DEC-022-audit-implementation-choices.md) Implementation choices of the audit service | PAT-016, PAT-021 | Hashing, partitions, signing times, legal hold codes, replay, limits and retry composition of `audit` | decided |
| [DEC-023](DEC-023-application-service-choices.md) Implementation choices of the application service | PAT-021 | Build order, operations and callers, data precedence, encryption, erasure and limits of `application` | decided |
| [DEC-024](DEC-024-integration-service-choices.md) Implementation choices of the integration service | PAT-016, PAT-018, PAT-019, PAT-021 | Providers, lanes, retries, repeated references, audit entries, callbacks and images of `integration` | decided |
| [DEC-025](DEC-025-onboarding-orchestrator-choices.md) Implementation choices of the onboarding orchestrator | PAT-016, PAT-021 | Build order, consumer-defined contracts, step tokens, resends and timers, calls to other services and the identity stand-in | decided |
| [DEC-026](DEC-026-callback-csrf-finding.md) SonarQube's CSRF finding on the provider callback | none | The finding on the signed callback of `integration` is marked accepted in SonarQube Cloud by the owner | decided |
| [DEC-027](DEC-027-identity-choices.md) Implementation choices of the identity service | PAT-016, PAT-021 | Codes, device binding, passkeys, step tokens, calls, records and what is not built | decided |
| [DEC-028](DEC-028-screening-choices.md) Implementation choices of the screening service | PAT-016, PAT-021 | What counts as a match, the two-person blocklist, the policy file, missing results, limits and records | decided |
| [DEC-029](DEC-029-document-choices.md) Implementation choices of the document service | PAT-016, PAT-019, PAT-021 | Object store, file encryption, read grants, terms and signing, limits and records | decided |
| [DEC-030](DEC-030-ekyc-choices.md) Implementation choices of the eKYC service | PAT-016, PAT-021 | Verdicts and the capture limit, age, the chip file, calls, thresholds, records and what is not built | decided |
| [DEC-031](DEC-031-risk-choices.md) Implementation choices of the risk service | PAT-016, PAT-021 | The rules and score, missing inputs, replay, the rule file, calls, records and what is not built | decided |
| [DEC-032](DEC-032-review-choices.md) Implementation choices of the review service | PAT-016, PAT-021 | Who proposes and confirms, reasons, queue order, working time, masking and openings, calls, records and what is not built | decided |
| [DEC-033](DEC-033-provisioning-choices.md) Implementation choices of the provisioning service | PAT-016, PAT-021 | Evidence of approval and signature, what a try is, lookup before creating, closing, calls, records and what is not built | decided |
| [DEC-034](DEC-034-notification-choices.md) Implementation choices of the notification service | PAT-016, PAT-021 | Which statuses send which message, fixed texts, tries, claiming, push target and receipt, contacts and what is not built | decided |
| [DEC-035](DEC-035-backup-encryption.md) Encryption of database backups | none | GnuPG with AES-256, one key for each database, decrypt before restore, and what stays unmet | decided |
| [DEC-036](DEC-036-scheduled-restore-drill.md) Restore drills without a delivery | none | The scheduled backup job drills after 30 days without a passed drill, alert after 40, and what stays unmet | decided |
| [DEC-037](DEC-037-telemetry-over-tls.md) Traces and metrics over TLS | none | Certificates for Jaeger and Prometheus, TLS-only receivers, senders that trust the local authority alone | decided |
| [DEC-038](DEC-038-staff-console-choices.md) Waiting lists, blocklist check, export and speed of the staff console | none | `console`, legal hold operations of `audit`, blocklist operations of `screening` (PRD-004) | decided |
| [DEC-039](DEC-039-channel-platform-choices.md) Platform choices of the onboarding channels | PC-011, PC-064, PAT-049, STC-017, STC-047 | `gateway`, `bff` and `console`: gateway product, pages, staff sessions, sign-in address, session length (PRD-004) | decided |
| [DEC-040](DEC-040-load-at-the-start-of-the-load-test.md) The load at the start of the load test | none | The load test of PRD-004 AC-016 lets its load rise over the first minute; `gateway` and `bff` stay as they are | decided |
| [DEC-041](DEC-041-console-sign-in-and-load-evidence.md) Evidence for the console's sign-in and for the load test | none | `STD-SEC-04`: required sign-in tests for OpenID Connect clients. `STD-TEST-06`: the load test stays a run by hand | decided |
| [DEC-042](DEC-042-mutation-threshold-and-penetration-test.md) Mutation threshold, mutation scope and the place of the penetration test | none | `test-quality.json` and the PIT scope of every service; when `scripts/test-penetration.py` runs | decided |
| [DEC-043](DEC-043-reuse-of-a-phone-verification.md) Reuse of a phone verification | none | How long and how often a confirmed phone verification starts an application, in `identity` and `onboarding` | decided |
| [DEC-044](DEC-044-penetration-test-regression-checks.md) Deterministic checks for the findings of the penetration test | none | `SEC-20` and its `REGR` rules, upload limits, `x-proof` in request contracts and the shared stand-in of `integration` | decided |
| [DEC-045](DEC-045-credential-recovery-choices.md) Proof, wait, review and owner of a credential recovery | PAT-003, PC-009, PC-015 | `identity` and the services it uses to replace a lost device or passkey (PRD-005) | decided |
| [DEC-046](DEC-046-credential-recovery-risks.md) Accepted risks of the credential recovery and a repeated message | PAT-017 | Two accounts under one number, a dismissed objection, and the message about the wait (SAD-005) | decided |
| [DEC-047](DEC-047-credential-recovery-implementation.md) Implementation choices of the credential recovery | none | The `CHIP` file, the signed hashes and further choices of release 0.3.0 | decided |
| [DEC-048](DEC-048-recovery-message-sent-event.md) How `message-sent` tells of a message about a recovery | STC-034 | The event `notification.message-sent.v1` and the compatibility gate (SAD-005) | pending |

Statuses: `pending` awaits a user decision; `decided` records an explicit answer;
`superseded` links to a replacement; `withdrawn` explains why the choice is no
longer needed. A recommendation never changes a record to `decided`.

## When

Create a pending record when a concrete task encounters an unresolved choice. Mark it decided only after an explicit answer; withdraw it if the choice is no longer needed, or supersede it when requirements change. Existing explicit instructions count as a decision within their scope.

## How

Prepare evidence and concrete options before asking. Record the answer and its conditions before applying the dependent choice, while continuing independent work. Use the same eight sections for each record.

### Decision record template

```markdown
# DEC-NNN: Decision title

## What

Define the concrete decision being requested or recorded.

- Status: pending
- Conflict / relationship IDs: applicable PC-NNN, PAT-NNN, and/or STC-NNN (link to catalog sections)
- Opened: YYYY-MM-DD
- Decided: pending
- Decision maker: pending
- Supersedes / superseded by: none

## Why

Describe the trigger, current standards, business invariants, measurable targets,
and evidence. Separate confirmed requirements from assumptions. Explain why a
choice is needed and what work depends on it.

## Where

Identify the affected project, service, profile, operation or workflow step,
resource, schema or contract, and environment. Link affected documents and related
decisions. A scoped decision does not automatically apply elsewhere.

## When

State applicability conditions and when this decision must be revisited. For
standards, identify specification versions, requirement levels (such as MUST,
SHOULD, or MAY), authority, and measurable configuration limits. Distinguish
approved requirements from illustrative rules or proposed defaults.

## How

### Recommendation and question

Describe the concrete options, recommend one with reasons, and ask a focused
question. Identify independent work that can proceed while the answer is pending.
A recommendation is not an approved decision.

For pattern combinations, include relationship type, ordering or consistency
guarantees, composition order, and configuration constraints. Mark unverified
compatibility assumptions explicitly.

### User decision

Pending. After an explicit answer, record the selected option, rationale if
provided, conditions, and a conversation reference or faithful summary of the
instruction. Do not invent a rationale or treat silence as a decision.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A | ... | ... | ... |
| B | ... | ... | ... |

Record accepted consequences and any mitigations for the selected option.

## Anti-patterns

Identify mistakes that would undermine this decision, such as applying it outside
its scope, silently relaxing a requirement, or treating an unverified assumption
as evidence. Make these specific to the actual choice.

## Verification

Record affected documentation and implementation work, the checks required to
verify the chosen behavior, evidence obtained, and any remaining uncertainty.

For a standards exception, identify the requirement being varied, its scope,
decision authority, rationale, conditions, and review or expiry trigger. Link
verification evidence for the resulting requirement or approved exception.
Keep the original decision when a later record supersedes it.
```

## Trade-offs

Written decisions improve traceability and reuse but add upkeep. Keep each record proportional to the actual choice and group related conflict IDs only when they share a scope and resolution.

## Anti-patterns

Recording a recommendation as approved, inventing the user's rationale, turning every catalog entry into a pending decision, and overwriting a prior decision instead of preserving its history.

## Verification

Check that each index link resolves, status matches the record, conflict IDs exist, and the chosen behavior stays within the documented scope. Confirm that decided records contain an explicit user answer and that implementation evidence and exception review conditions are recorded.
