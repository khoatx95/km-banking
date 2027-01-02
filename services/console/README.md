# console

The pages of staff ([SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md),
[PRD-004](../../docs/prd/PRD-004-onboarding-channels.md) FR-013 to FR-025). A member of staff signs
in at Keycloak with a password and a second factor; a reviewer then reads and decides the cases that
wait, an operator retries or gives up the applications that stopped, an auditor searches the audit
log, two compliance people place legal holds and put a blocklist in force, and support suspends
credentials and records objections for a caller
([PRD-005](../../docs/prd/PRD-005-credential-recovery.md)). It calls `review`, `onboarding`,
`audit`, `screening` and `identity` as the person who is signed in. The pages are made on the server, with no script and
nothing stored in the browser
([DEC-039](../../knowledge/decisions/DEC-039-channel-platform-choices.md)).

- Base package: `com.kbi.console`
- Java 21, Spring Boot, Thymeleaf; its own PostgreSQL database; no broker
- Runbook: [RUNBOOK.md](RUNBOOK.md)

## Pages

| Role | Pages |
| --- | --- |
| `reviewer` | The waiting cases; a case with its findings; take and release it; propose a reason; confirm or send back another reviewer's proposal; show the identity number or a file |
| `operator` | The applications that stopped; retry one; give one up, after a second page that asks |
| `support` | One page: suspend the credentials of the customer of a phone number, or record the objection of a caller. The answer is `DONE` or `NO_ACCOUNT`; the number travels in the body of the form only |
| `auditor` | Search of the audit log by application, actor, action and time (UTC), page by page; the legal hold requests by state, without actions |
| `compliance` | The legal hold requests: ask to place or lift a hold, confirm another person's request; the blocklist: propose a whole list from a file, approve another person's proposal with an own copy |

A case about a recovery is listed as such, shows who objected and when, and compares the new selfie
with the chip and with the selfie of the onboarding; it shows no identity number.

A person with no role of the console gets no session, and a person with both `auditor` and
`compliance` sees the pages of neither, because `audit` refuses such a token.

A blocklist file has one identity number of 12 digits a line, at most 50,000 lines and 1 MB. It is
read in memory and passed to `screening`; nothing is written to the disk or the database, and no
page or log shows a number. A refused file names the line, never its content. The identity number and files are shown on one
page that is not stored and has no address to fetch again; every page with customer data replaces
itself after 15 minutes. The contract of the pages is [api/openapi.yaml](api/openapi.yaml).

## Sessions

| Rule | How |
| --- | --- |
| Sign-in | Code flow with PKCE, always a new authentication; refused without the second factor (`acr` 2), with an authentication older than 5 minutes or without a role |
| Cookie | `__Host-console`: a random identifier, `Secure`, `HttpOnly`, `SameSite=Lax`; the database holds only its hash |
| Tokens | Encrypted in the database with `CONSOLE_SESSION_KEY`; never sent to the browser |
| Calls | The session's token is exchanged for a token of one service, for that call |
| End | 15 minutes without a request, 8 hours after authentication, or sign-out; the Keycloak session ends with it |
| Changes | Every change is a form with the token of the session |

Keycloak gets the flow `staff-browser`, the client `console` and the scopes of its audiences from
delivery ([platform_local.py](../../scripts/platform_local.py)). Run again, it changes nothing.

## Layout

One Maven module, hexagonal
([source structure](../../knowledge/architecture/01-code-architecture.md#source-structure)):

| Package | Content |
| --- | --- |
| `domain` | Roles, the limits of a session, the reasons of a review and of a legal hold, the blocklist file, the reasons of support, refusals |
| `application` | Sign-in, sessions, review, recovery, audit search, legal holds, blocklist and support; ports for the database, Keycloak and the services |
| `adapter.in.web` / `.scheduling` | The pages and their filters; the job that removes ended rows each minute |
| `adapter.out.client` / `.persistence` / `.crypto` / `.metrics` | Keycloak and the services with their breakers; the two tables, encrypted columns |
| `bootstrap` | Security rules, clients, settings and wiring |

## Build and test

```sh
./mvnw --batch-mode verify          # compile, unit and integration tests, coverage
./mvnw --batch-mode verify org.pitest:pitest-maven:mutationCoverage
python3 ../../scripts/test-deployed.py console    # against a real Keycloak, review, audit and screening
```

The integration tests need Docker for PostgreSQL; a listener with its own certificate stands in for
Keycloak and the five services.
