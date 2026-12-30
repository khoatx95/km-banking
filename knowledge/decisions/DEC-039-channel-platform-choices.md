# DEC-039: Platform choices of the onboarding channels

## What

Five choices that the architecture of [PRD-004](../../docs/prd/PRD-004-onboarding-channels.md) needs and that
no earlier record makes: what the gateway is built with, how the staff console makes its pages, where a staff
session is kept, how a staff browser reaches the sign-in page, and how long a session lasts in total.

- Status: decided
- Conflict / relationship IDs: [PC-011](../principles/12-principle-conflicts.md) (Q3),
  [PC-064](../principles/12-principle-conflicts.md) (Q5),
  [PAT-049](../patterns/12-pattern-conflicts.md) (Q1), [STC-017](../standards/13-standard-conflicts.md#how) (Q3),
  [STC-047](../standards/13-standard-conflicts.md#how) (Q4)
- Opened: 2026-12-30
- Decided: 2026-12-30
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

Confirmed requirements that lead to the questions:

- **Q1:** the gateway limits each client address to 100 requests in 1 minute and 10 one-time passwords in 60 minutes,
  removes forwarding headers and stores no file (PRD-004 FR-001 to FR-003, FR-007). A new Maven group needs approval
  ([DEC-013](DEC-013-factory-rules.md#rules) K23 Q2).
- **Q2:** staff use a browser (FR-013 to FR-018, FR-020 to FR-025). No service of this repository has pages yet.
- **Q3:** a staff session ends after 15 minutes without activity (FR-013), but DEC-013 K30 Q2 allows no HTTP session in
  production code. The console therefore has to keep its sessions in another way.
- **Q4:** the gateway is the only entry from outside and routes only to `bff` and `console` (FR-001). Sign-in with the
  authorization code flow (FR-013) needs the browser to open a page of Keycloak, which is neither of the two.
- **Q5:** FR-013 limits a session by inactivity only. PC-064 asks for a limit in total as well.

[SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md) could not be approved before this record was decided
([DEC-018](DEC-018-architecture-documents-for-prds.md)).

## Where

`gateway`, `bff` and `console`, and their containers in `deploy/local/compose.yaml`.

## When

Release 0.2.0 in the local stack. Revisit Q1 and Q4 when a hosting environment is chosen.

## How

### Recommendation and question

**Q1. What is the gateway built with?**

- **A: Spring Cloud Gateway as the Java service `gateway` (recommended).** It gets the same tests, image checks, logs,
  traces and service level objectives as every other service. Release 2026.0.1 is built for Spring Boot 4.2.1, the approved version. It adds the
  Maven group `org.springframework.cloud`, and the exact limit of FR-003 is own code.
- **B: HAProxy as a configured container.** Small and fast, and its counters fit FR-003 without own code. It is the first
  component of its kind here: build checks, logs, metrics and objectives need their own solution.

**Q2. How does the console make its pages?**

- **A: pages made on the server with Thymeleaf (recommended).** No second language or build, no data in browser
  storage, and a strict content policy. Each action loads a page.
- **B: a single-page application with a backend.** Smoother to use. It adds a JavaScript build, its dependencies and
  their checks, and state in the browser that NFR-005 forbids to keep.

**Q3. Where is a staff session kept?**

- **A: in a table of the console's own PostgreSQL database (recommended).** Sign-out and expiry take effect at once, and
  every instance can serve every request, so K30 Q2 holds. It adds a database.
- **B: in an encrypted cookie.** No database. A copied cookie stays usable until it expires, also after sign-out.
- **C: in the memory of the console.** The simplest code. It needs an exception to K30 Q2, and a restart signs everyone out.

**Q4. How does a staff browser reach the sign-in page?**

- **A: Keycloak keeps its own address beside the gateway (recommended).** The gateway stays as FR-001 says. Keycloak
  counts as an outside identity provider, as in a bank. The 12 services lose the ports they publish on the
  machine today, because AC-003 refuses them.
- **B: through a third route of the gateway.** One address for everything. This contradicts the approved FR-001, so it needs
  a new PRD.

**Q5. How long does a staff session last in total, even with activity?**

- **A: 8 hours (recommended).** One working day with one sign-in.
- **B: 12 hours.** Covers long shifts. A stolen session lives longer.
- **C: no limit in total.** Only inactivity ends a session.

Question: do you accept option A for Q1 to Q5?

### User decision

On 2026-12-30 the user chose option A, the recommended one, for each of the five questions. They gave no further reasons.

What follows from the answers:

- **Q1:** the Maven group `org.springframework.cloud` is approved for `gateway` only. It is added to
  `config/conftest/policy/dependencies.rego` in the change that creates the service.
- **Q3:** the console does not use the HTTP session of the servlet container, so DEC-013 K30 Q2 has no exception.
- **Q4:** FR-001 is read as follows. The gateway is the only entry to `bff`, `console` and the services of the core.
  Keycloak is an identity provider beside them. The tools of the machine's operator and the Kafka address for outside readers
  (PRD-003 FR-010) keep their addresses, because they offer no operation of a service.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 A: Spring Cloud Gateway | Same delivery and evidence as every service | More memory; new Maven group; limit is own code | FR-001 to FR-003, NFR-002 |
| Q1 B: HAProxy | Small; exact counters built in | A second kind of component to check and watch | FR-001 to FR-003; NFR-002 needs own measurement |
| Q2 A: server pages | One language; nothing kept in the browser | A page load for each action | FR-013 to FR-025, NFR-005 |
| Q2 B: single page | Smoother | Second build and dependency tree | Same, with more to prove for NFR-005 |
| Q3 A: own table | Immediate sign-out; any instance | One more database | FR-013, K30 Q2 |
| Q3 B: cookie | No database | A copied cookie survives sign-out | FR-013; K30 Q2 |
| Q3 C: memory | Least code | Lost at a restart; one instance only | FR-013; K30 Q2 unmet |
| Q4 A: own address | Gateway as approved | A second published address | FR-001 for the services |
| Q4 B: third route | One address | Needs a new PRD | FR-001 unmet |
| Q5 A: 8 hours | Bounded theft; one sign-in a day | Sign-in during a long shift | PC-064 |
| Q5 B: 12 hours | Fewer sign-ins | Longer exposure | PC-064 |
| Q5 C: none | No interruption | Unbounded with activity | PC-064 open |

## Anti-patterns

- Keeping a token, an identity number or an image in browser storage.
- Trusting a forwarding header that a caller sent.
- Publishing a port of a core service to make a test or a repair easier.
- Counting requests with a bucket that refills during the minute, which lets more than 100 through.

## Verification

- `python3 scripts/check-docs.py` checks this record and its index row.
- `python3 scripts/check-sad.py` checks that the related decisions of SAD-004 are decided before its approval.
- PRD-004 AC-003, AC-004, AC-012 and AC-014 describe the tests. Nothing is built yet, so none has run.
