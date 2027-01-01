---
id: SAD-004
title: Onboarding Channels Architecture
prd: PRD-004
status: approved
owner: Repository owner
reviewers:
  - Repository owner (security review)
approvers:
  - Repository owner
approved_at: 2026-12-30
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-002
  - DEC-013
  - DEC-016
  - DEC-018
  - DEC-019
  - DEC-022
  - DEC-025
  - DEC-027
  - DEC-028
  - DEC-029
  - DEC-032
  - DEC-038
  - DEC-039
tags:
  - onboarding
  - channels
---

# SAD-004: Onboarding Channels Architecture

## Overview

This document describes how `gateway`, `bff` and `console` meet
[PRD-004](../prd/PRD-004-onboarding-channels.md), and what changes in `onboarding`, `document`, `audit` and
`screening`. [SAD-001](SAD-001-onboarding-core.md) describes the services behind them.

The design has one central idea: the three new parts decide nothing about an application. They carry the caller's own
proof to the service that owns the step, and that service checks it. A mistake in a channel can therefore refuse a
request, but it cannot give a person more rights.

```mermaid
flowchart LR
  APP["Test client in place of the app"] --> GW
  STAFF["Staff browser"] --> GW
  STAFF -->|"sign-in page"| KC["Keycloak"]
  subgraph edge["Network edge"]
    GW["gateway"]
    GW --> BFF["bff"]
    GW --> CON["console"]
  end
  CON --> CDB[("console-db")]
  CON -->|"tokens"| KC
  subgraph services["Network services"]
    ONB["onboarding"]
    IDN["identity"]
    DOC["document"]
    NOT["notification"]
    REV["review"]
    AUD["audit"]
    SCR["screening"]
  end
  BFF --> ONB & IDN & DOC & NOT
  CON --> REV & ONB & AUD & SCR
```

## Constraints

These points are decided and not reopened here.

| Constraint | Source |
| --- | --- |
| Spring Cloud Gateway, pages made on the server, sessions in the console's database, Keycloak at its own address, 8 hours in total | [DEC-039](../../knowledge/decisions/DEC-039-channel-platform-choices.md) |
| Both waiting lists, the approver's own copy of a blocklist, no export, 2 seconds | [DEC-038](../../knowledge/decisions/DEC-038-staff-console-choices.md) |
| No HTTP session in production code; any instance can serve any request | [DEC-013](../../knowledge/decisions/DEC-013-factory-rules.md#rules) K30 Q2 |
| Calls to another service pass a circuit breaker; one database per service, reachable only by its owner | DEC-013 K7, K9 |
| Step token of `identity` for customers, Keycloak tokens for staff and services, one audience per service token | [SAD-001](SAD-001-onboarding-core.md#security), [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md) |
| One transition table per workflow version | [SAD-001](SAD-001-onboarding-core.md#workflow-versions) |
| Local stack and synthetic data only | [PRD-004](../prd/PRD-004-onboarding-channels.md#overview) |

## Building Blocks

### New parts

All three are Java services with the hexagonal structure of the others and the communication style `request-response`.
None of them publishes or consumes events.

| Part | Responsibility | Data |
| --- | --- | --- |
| `gateway` | Routes, limits per address, forwarding headers, TLS towards the outside | Counters in memory |
| `bff` | One API for the app; relays each step to its owner; returns the texts | None |
| `console` | Staff authentication, sessions and pages | `console-db`: sessions only |
| Test client | Plays the app and its phone; a tool under `tools/`, never part of a service image | In memory |

### Parts of the gateway

| Part | Responsibility |
| --- | --- |
| Route list | Exactly two routes, `/api/v1/**` to `/v1/**` of `bff` and `/console/**` to `console`; every other path gets HTTP 404 |
| Path check | Refuses a path with encoded separators or dot segments with HTTP 400 before a route is chosen |
| Header rewrite | Removes `Forwarded`, `X-Real-IP` and every `X-Forwarded-*` header, then sets `X-Forwarded-For`, `-Host` and `-Proto` from the connection |
| Address limits | Two sliding windows per client address |

The servlet variant of Spring Cloud Gateway is used, because every other service runs on servlets with virtual threads.

### Changes in existing services

| Service | Change |
| --- | --- |
| `onboarding` | Workflow version 2 with the acceptance of the terms; resource for the current terms; list of applications in `MANUAL_RECOVERY` |
| `document` | Resource that returns the text of one version of the terms to the customer |
| `audit` | List of legal hold requests by status |
| `screening` | List of waiting blocklist imports; approval compares the approver's copy |
| Keycloak realm | Confidential client `console` in place of the public client `review-console`; second factor as an authentication level |

`identity`, `notification` and `review` keep their contracts.

## Contracts

### API for the app

`bff` keeps the paths of the owning service, so that a step is easy to follow through the logs.

| Operation of `bff` | Owner | Proof sent to the owner |
| --- | --- | --- |
| Send and confirm a one-time password; start an application | `onboarding` | Service token of `bff` |
| Device challenge; step token | `identity` | Service token of `bff` |
| Consent, customer data, passkey, submission, status, cancellation | `onboarding` | Step token |
| Current terms; acceptance of the terms | `onboarding`, text from `document` | Step token |
| File upload | `document` | Step token |
| Push target, push receipt | `notification` | Step token |
| Consent texts | `bff` | None; public text |

A customer operation without a step token gets HTTP 401 from `bff`. The token is checked by the owner, which answers HTTP 404
for another application. `bff` never uses its service token for a request that came with a step token or that lacks one.

### New and changed operations

| Provider | Operation | Caller | Rule |
| --- | --- | --- | --- |
| `onboarding` | `GET /v1/applications/{applicationId}/terms` | Step token | Version and digest of the terms to accept now |
| `onboarding` | `POST /v1/applications/{applicationId}/terms-acceptances` | Step token | Version and digest in the body, `Idempotency-Key`; another digest or status gets HTTP 409 |
| `onboarding` | `GET /v1/applications?status=MANUAL_RECOVERY` | Role `operator` | Application ID, time of the status and neutral reason; cursor pages |
| `document` | `GET /v1/applications/{applicationId}/terms/{version}` | Step token | Text of an approved version |
| `audit` | `GET /v1/legal-holds?status=` | Roles `auditor`, `compliance` | Existing request type; cursor pages |
| `screening` | `GET /v1/blocklist-imports?status=PENDING` | Role `compliance` | Import ID, proposer, time, and the numbers of entries, additions and removals; cursor pages |
| `screening` | `POST /v1/blocklist-imports/{importId}/approval` | Role `compliance` | Now needs the approver's copy in the body |

The approval in `screening` is a breaking change of its contract. The console is its only caller, so the
contract stays at version 1, and the change is entered in the list of approved breaking changes with a reference to DEC-038
([DEC-002](../../knowledge/decisions/DEC-002-vulnerability-and-api-compatibility-gates.md)). The other changes only add
operations.

### Texts

| Text | Kept in | Why there |
| --- | --- | --- |
| Terms | `document`, as today | It signs the text and refuses another digest; a second copy could differ |
| Which terms apply | `onboarding`, as today | It sends version and digest for signing |
| Consent texts | `bff`, as files with version, approver and approval time | No service keeps them today; `application` stores only the version that the customer saw |

For the terms, `bff` reads version and digest from `onboarding` and the text from `document`, computes SHA-256 over the text and
returns it only when the digest is equal. Otherwise it answers HTTP 503 and raises a metric. The start of `bff`
fails when a consent text has no approval.

## Data

### Gateway counters

One window per address holds the times of the last 100 admitted requests, and one the times of the last 10 one-time
password requests. The 101st request within 60 seconds is refused, whatever its distance to the full minute.
A token bucket is not used, because it refills during the minute and would admit more than 100.

- `Retry-After` is the time until the oldest entry leaves the window. A refused request does not enter the window.
- An IPv6 client counts by its /64 network, because one client controls all addresses in it.
- At most 100,000 addresses are kept, and an address without requests for 60 minutes is removed. This needs up to 100 MB.
  When the store is full, the address that was idle longest is removed.
- The counters belong to one instance and are lost at a restart, as PRD-004 allows with the scope `per-instance`.

### Console database

| Table | Content | Kept |
| --- | --- | --- |
| `staff_session` | SHA-256 of the session ID, subject, encrypted Keycloak tokens, CSRF token, time of authentication and of last activity | Until sign-out or expiry |
| `sign_in_attempt` | SHA-256 of `state`, encrypted PKCE verifier and `nonce` | 5 minutes, used once |

Tokens are encrypted with AES-256-GCM, and the row ID is authenticated with them. A copy of the database gives neither a session
ID nor a token. The tables hold no customer data. A job removes ended rows each minute.

### Acceptance of the terms

`onboarding` gets the insert-only table `terms_acceptance` with application ID, version, digest, time and the sequence
number of the status in which the acceptance was given. That number and the application ID are unique together, so one stay in
`SIGNING_PENDING` has at most one acceptance. When the terms change and the application returns to `SIGNING_PENDING`, the
customer accepts again. The rows are erased with the application.

### Blocklist

No table is added in `screening`. The additions and removals are computed from the hashes of both lists when the list is read,
because the list in force can change after a proposal. An import that is older than the list in force cannot be approved any more, so
the waiting list leaves it out.

## Runtime View

### From approval to signature

```mermaid
sequenceDiagram
  participant A as App
  participant B as bff
  participant O as onboarding
  participant D as document
  Note over O: approved, SIGNING_PENDING, 7-day limit starts, no command
  A->>B: status
  B->>O: status, step token
  O-->>A: next action SIGN_TERMS
  A->>B: current terms
  B->>O: version and digest
  B->>D: text of this version
  Note over B: SHA-256 of the text must equal the digest
  B-->>A: text, version, digest
  A->>B: accept version and digest
  B->>O: accept, step token and Idempotency-Key
  alt digest of the current terms
    Note over O: one transaction for acceptance, audit entry and signing command
    O-->>A: next action WAIT
    O->>D: signing-requested, through Kafka
    D-->>O: terms-signed
  else another digest
    O-->>A: 409, read the terms again
  end
```

Four points differ from workflow version 1:

1. **No command on entry.** Entering `SIGNING_PENDING` starts the 7-day limit and sends nothing.
2. **The acceptance is not a status change.** A change into the same status would cancel all timers and start the 7 days again.
   The acceptance therefore opens the signing command within the status and leaves the timer alone.
3. **The accepted terms count.** The command, each repetition of it and the comparison with the result use the accepted
   version and digest, not the configured ones. New terms that appear between acceptance and signature do not
   invalidate what the customer accepted.
4. **Next action.** It is `SIGN_TERMS` without an acceptance and `WAIT` after it. In version 1 it becomes `WAIT`, because the
   customer has nothing to do there.

### Changing the workflow version

New applications start with version 2 only when `onboarding.features.terms-acceptance-enabled` is on. The release knows both
versions whatever the flag says. Open applications keep version 1 and its table. The flag is
turned on only after a delivery of this release has succeeded. The rollback is to turn the flag off; an image from
before this release cannot continue an application of version 2, so it is not deployed again while one is open.

### Staff authentication

```mermaid
sequenceDiagram
  participant W as Browser
  participant C as console, through gateway
  participant K as Keycloak
  W->>C: any page, no session
  C->>C: store state, nonce and PKCE verifier
  C-->>W: redirect to Keycloak, fresh sign-in with second factor
  W->>K: password and second factor
  K-->>W: redirect with code
  W->>C: code and state
  C->>K: code and PKCE verifier
  K-->>C: tokens
  C->>C: check nonce, sign-in time and authentication level
  alt second factor used
    C-->>W: new session cookie
  else
    C-->>W: refused, no session
  end
```

The console always asks Keycloak for a fresh authentication and checks its time in the ID token. Without this, the
single sign-on session of Keycloak would let a person back in after 16 minutes without any question.

A session ends 15 minutes after the last request, 8 hours after the authentication, or at sign-out, whichever is first. The console
then deletes the row and ends the session at Keycloak. The session limits of the realm are longer than those of the console, so the
console alone decides when a session ends.

### A request of a member of staff

1. The console finds the session by the hash of the cookie, checks both limits and records the activity.
2. It renews the person's token when that has expired. A lock on the session row makes two requests at once renew it only once.
3. It exchanges the token at Keycloak for one with a single audience, the called service. The scopes `aud-<service>` that the services
   use among themselves serve here too.
4. The called service checks the role and writes the person into its audit entry, as today.

### Opening a number or a file

Opening is a form submission of the reviewer who holds the case. `review` writes the audit entry before it
returns the content. The console places the value or image into one page that is not stored, and never offers an address from which
the content could be fetched again. `review` returns the name and date of birth together with the number, so the page shows all three.

Each page with customer data replaces itself by a page without data after 15 minutes. A screen that was left open thus shows nothing
after the session has ended.

### Blocklist import

```mermaid
sequenceDiagram
  participant P as Proposer
  participant Q as Approver
  participant C as console
  participant S as screening
  P->>C: file with one number per line
  C->>S: proposal with a new import ID
  Note over S: stores keyed hashes only
  Q->>C: waiting imports
  C->>S: list
  S-->>Q: proposer, time, entries, additions, removals
  Q->>C: own copy of the list
  C->>S: approval with the copy
  alt same set of hashes
    S-->>Q: in force
  else
    S-->>Q: 409, nothing changed
  end
```

The console reads a file of at most 1 MB in memory, which holds 50,000 numbers with line ends. The limit for
keeping an upload in memory equals the largest upload, so the server never writes a temporary file. An error names the line, never
its content. `screening` hashes the copy, compares the two sets in the transaction of the approval and drops the copy.

## Security

### Who may call what

| Caller | Proof | Reaches |
| --- | --- | --- |
| Anyone outside | None | The gateway and Keycloak |
| Customer | Step token | The own application, through `bff` |
| Staff | Session cookie of the console, then a Keycloak token per service | The pages of the role, through `console` |
| `bff` | Service token of its Keycloak client | The five operations before a step token exists |

`gateway` is only on the network `edge`, so it has no connection to a core service even when a route is wrong. `bff` and `console` are on
`edge` and `services`. Both listen on TLS with certificates of the local authority, and every caller checks them.

The health path of each part is outside the routed prefixes. The console serves its pages under `/console` with explicit paths and not with a
context path, because a context path would move the health path below the routed prefix.

### Roles in the console

| Role | Pages |
| --- | --- |
| `reviewer` | Case queue, case, take, release, propose, confirm, open |
| `operator` | Stopped applications, retry, abandon with a confirmation page |
| `auditor` | Audit search, legal hold requests without actions |
| `compliance` | Legal hold requests with actions, blocklist |

The menu follows the roles in the token. A person with both `auditor` and `compliance` sees neither set, because `audit` refuses
such a token ([DEC-022](../../knowledge/decisions/DEC-022-audit-implementation-choices.md)). The pages are
convenience; the called service refuses with HTTP 403.

### Browser

- **Cookie.** Random 256-bit ID in a `__Host-` cookie with `Secure`, `HttpOnly` and `SameSite=Lax`. Each authentication creates a new ID.
- **Address.** The console is opened at `https://127.0.0.1:18300` and Keycloak at `https://localhost:18443`. Cookies ignore the
  port, so two different host names keep the cookies of the two apart.
- **Forms.** Every change is a `POST` with the CSRF token of the session.
- **Storage.** Every answer has `Cache-Control: no-store`. Sign-out also sends `Clear-Site-Data` for cache and storage. The pages use no script and
  no browser storage.
- **Content policy.** Nothing is loaded from elsewhere, scripts and frames are forbidden, and images come only from the page itself.

### Errors and logs

`bff` returns the HTTP status and a reason code from an allow-list. It replaces the text of the owner, and an unknown reason becomes a general one.
The status codes, next actions and reasons come from `onboarding` unchanged, so a sanctions match looks like every other review.

The three parts log method, route template, status, duration and trace ID. They do not log paths with values, queries, headers or bodies.
The gateway starts the trace, and it ignores a trace ID that comes from outside. Client addresses are kept in the counters only.

## Failure Handling

### Time limits

Each outer limit is longer than the one inside it, so the inner part gives the answer.

| Request | Gateway | `bff` or `console` |
| --- | --- | --- |
| Step or page | 25 s | 20 s |
| File upload, blocklist file | 65 s | 60 s |

### Retries and breakers

No channel repeats a request. The app repeats a step with the same `Idempotency-Key`, and `onboarding` repeats commands. This keeps the single
owner for retries of [SAD-001](SAD-001-onboarding-core.md#one-owner-for-retries).

`bff` and `console` have one circuit breaker per called service, and the gateway one per route. Each opens at 50% failures of the last 20 calls,
at least 10, for 10 seconds, as in the other services. An answer below 500 is not a failure.

### Failures and reactions

| Failure | Reaction |
| --- | --- |
| A core service is down | HTTP 503 with `Retry-After` for its steps only; the console shows which area is unavailable |
| `document` is down, the terms cannot be shown | HTTP 503; nothing can be accepted, and the 7 days continue |
| Connection lost after the acceptance | The app repeats with the same key and gets the first answer |
| Keycloak is down | The console answers HTTP 503, because each page needs a token for a service. Customer steps behave as in [SAD-001](SAD-001-onboarding-core.md#failures-and-reactions): they fail with HTTP 503 after 1 to 5 minutes |
| `console-db` is down | The console answers HTTP 503; customers are not affected |
| Upload stops half-way | The connection to `document` is closed, and `document` keeps nothing |
| Journey flag off | Every operation of `bff` answers HTTP 503; the console and running workflows continue |
| Two people act on one case, hold or import | The owner answers HTTP 409; the console shows the present state |

## Deployment

### Containers

| Container | Networks | Published |
| --- | --- | --- |
| `gateway` | `edge` | `127.0.0.1:18300` |
| `bff` | `edge`, `services` | No |
| `console` | `edge`, `services`, `console-data` | No |
| `console-db` | `console-data` | No |

Jaeger and Prometheus join `edge` as well, because the gateway sends its traces and metrics there.

### Ports of the core services

The 12 services publish their APIs on the machine today, which AC-003 forbids. The Compose file for deployment loses these ports, and a
second file adds them for the throwaway test stack only. A policy check allows published ports to a fixed list of containers. This changes
three things:

- Delivery reads the result of the container's own health check in place of a request to the port.
- The runbooks replace requests to the ports, such as the replay of dead letters, by a container that joins `services` for one request.
- The gateway has no path for callbacks of providers. The simulated and local providers are inside the network; a hosted environment needs
  its own entry for them.

### Settings

| Setting | Local stack |
| --- | --- |
| `bff.features.journey-enabled` | On |
| `onboarding.features.new-applications-enabled` | On |
| `onboarding.features.terms-acceptance-enabled` | On |
| `audit.features.search-enabled` | On |

The realm is imported only once. Delivery therefore applies the client `console` and the authentication level to a running Keycloak, as it does
for the service clients.

### Order of building

1. The changes in `onboarding`, `document`, `audit` and `screening`, each with its own release.
2. `gateway`, with a test for the limits, the headers and a 10 MB body.
3. `bff` and the test client, up to an automatically approved application.
4. The realm changes, `console` with staff authentication, then review and recovery pages.
5. The audit, legal hold and blocklist pages.
6. Removal of the published ports, then the load test.

Each new part joins the C4 model, the service level objectives and the runbooks in the change that creates it.

### Test client and load test

The test client runs as a container in the Compose profile of the simulators. It accepts only the address of the gateway in the local stack and
trusts only the local certificate authority, so it cannot talk to another system. It reads one-time passwords and push messages from the provider simulator
over a network that only the two share, as a phone receives them. The simulator has to keep these messages for it.

The load test needs at least 100 client addresses: 1,000 applications in one hour need 1,000 one-time passwords, and one address may ask
for 10. The generator therefore runs inside the test stack with its own range of addresses. The limits are not raised for the test.

## Requirement Coverage

| Requirement | How it is met |
| --- | --- |
| FR-001 | Two routes, a gateway on the network `edge` only, and no published port of a core service |
| FR-002 | Header rewrite before routing |
| FR-003 | Two sliding windows per address |
| FR-004 | Operations of `bff` in the table of the API for the app |
| FR-005 | Service token of `bff` for five fixed operations; every other call carries the received step token |
| FR-006 | `Idempotency-Key` passed as received; no retry in `gateway` or `bff` |
| FR-007 | The body is streamed with its length through both parts, without buffering to disk |
| FR-008 | Digest from `onboarding`, text from `document`, comparison in `bff`; consent texts as approved files |
| FR-009 | Status passed through; allow-list for error reasons |
| FR-010 | Workflow version 2 and `terms_acceptance`, written with the audit entry and the command in one transaction |
| FR-011 | Next action from the presence of an acceptance; the acceptance does not touch the timer |
| FR-012 | `workflow_version` per application; version 1 keeps its table |
| FR-013 | Authorization code flow with PKCE, check of the authentication level, `staff_session` with 15 minutes and 8 hours |
| FR-014 | Menu by role; role check in the called service with the person's own token |
| FR-015 | Queue of `review` in its order; the due time marks late cases; take and release |
| FR-016 | Masked case; opening by form submission; `review` checks the holder |
| FR-017 | Proposal and confirmation of `review` with its list of reasons |
| FR-018 | New list of `onboarding` for operators; confirmation page before abandoning |
| FR-019 | Test client in the simulator profile, bound to the local gateway and authority |
| FR-020 | Search of `audit` with its cursor pages |
| FR-021 | Request and confirmation of `audit`, which refuses the own request |
| FR-022 | New list of `audit` for both roles; actions only for `compliance` |
| FR-023 | File read in memory, proposal and approval of `screening` |
| FR-024 | New list of `screening` with numbers of entries only |
| FR-025 | No temporary file, no logged content, errors by line number |
| FR-026 | Comparison of keyed hashes in the transaction of the approval |
| NFR-001 | Virtual threads, reused connections and local token checks; the overhead is the time in `gateway` and `bff` minus the time of the called service |
| NFR-002 | One objective of 99.5% for each of the three parts (DEC-013 K38) |
| NFR-003 | Cursor pages of 20 cases from the index of `review`; one exchange of a token per page |
| NFR-004 | Log and metric fields from allow-lists; a search for the test identities after the journeys |
| NFR-005 | No storage in `gateway` and `bff`; `no-store`, `Clear-Site-Data` and pages that replace themselves |
| NFR-006 | TLS on every listener, including the database; certificates of the local authority |
| NFR-007 | Cursor pages on indexed columns; additions and removals computed in one query for the page |

## Risks and Trade-offs

| Topic | Consequence | Handling |
| --- | --- | --- |
| Streaming in the gateway product | A filter that buffers a body would break FR-007, and `document` refuses an upload without a length | Tested with 10 MB in step 2 before `bff` is built |
| Authentication level in Keycloak | How this version reports the second factor, and what it does with a forced authentication, is not yet tried | Tested first in step 4; the console refuses a token without the expected level |
| One address shared by a group | Customers behind one shared address share 100 requests a minute | Accepted for the local stack; a hosted environment needs a new choice |
| Same machine as the caller | Docker can show every request from the machine with one address, so browser and test client may share a limit | AC-004 and the load test run from containers with their own addresses |
| One more hop twice | At most 50 ms for `gateway` and `bff` | Measured in the load test; both do no work besides relaying |
| Token exchange for each page | Keycloak gets one more request for each called service | Few staff; tokens can be kept in memory for their 5 minutes if NFR-003 needs it |
| Approver's copy from the proposer | The same mistake is approved | Cannot be checked by software (DEC-038); the page says where the copy has to come from |
| Browser and local authority | The browser warns until it trusts the local authority | The operator installs its certificate; checks are never turned off |
| Closed ports | Repairs by hand take one more step | Runbooks give the command |

## Open Questions

None.
