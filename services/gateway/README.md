# gateway

The only way in from outside
([SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md),
[PRD-004](../../docs/prd/PRD-004-onboarding-channels.md) FR-001 to FR-003). It passes `/api/v1/**`
to `bff` as `/v1/**` and `/console/**` to `console`, and nothing else. It checks no login: `bff` and
`console` do. It is built on the servlet variant of Spring Cloud Gateway
([DEC-039](../../knowledge/decisions/DEC-039-channel-platform-choices.md)).

What it does not have yet: `bff` and `console` are not built, so both routes answer 503.

- Base package: `com.kbi.gateway`
- Java 21, Spring Boot, Spring Cloud Gateway; no database, no broker, no token
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## What it does to a request

| Step | Rule |
| --- | --- |
| Limits | 100 requests a minute and 10 one-time passwords in 60 minutes for one address, else 429 with `Retry-After`. One IPv6 /64 network is one address |
| Path | A path or query that could be read two ways answers 400: dot segments, `;`, `\`, `//` and encoded separators |
| Body | A declared length of at most 10 MB and 64 KB; no length answers 411, a longer one 413 |
| Headers | What the client says about the connection or a trace is removed; the gateway sets `X-Forwarded-For`, `-Proto` and `-Host` from the connection and starts the trace |
| Call | No retry. A time limit of 25 seconds, 65 for a body over 64 KB, and one circuit breaker for each route |

A body is passed on while it arrives, with its length, and is written nowhere. The gateway parses
no body, so a form of the console arrives byte for byte. The settings are under `gateway` in
[application.yaml](src/main/resources/application.yaml).

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | The limits of one address over windows that slide |
| `application` | Admitting a request; the port of the counters |
| `adapter.in.web` | The filters: connection headers, access log, path, limits and size |
| `adapter.out.memory` / `.client` | Counters in memory; the calls of the routes with their breakers |
| `bootstrap` | Routes, clients, settings and wiring |

The contract of what the gateway answers itself is [api/openapi.yaml](api/openapi.yaml).

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests, coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
```

The tests need no Docker: two listeners with their own certificates stand in for `bff` and
`console`.
