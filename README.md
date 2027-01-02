# km-banking

Engineering knowledge, verification tooling and applications of KM Banking.

Fifteen applications exist: [gateway](services/gateway/README.md), the only way in from outside;
[bff](services/bff/README.md), the API of the app behind it; [audit](services/audit/README.md), the tamper-evident audit log of
customer onboarding; [application](services/application/README.md), the consent and encrypted
customer data of each onboarding application; [onboarding](services/onboarding/README.md), the
workflow of each application; [identity](services/identity/README.md), the verified phone
numbers, device bindings, passkeys and step tokens; [screening](services/screening/README.md), the
watchlist, blocklist and duplicate checks; [ekyc](services/ekyc/README.md), the checks of the
captured identity card and face; [risk](services/risk/README.md), the approve, review or reject
decision; [review](services/review/README.md), case review by two people;
[provisioning](services/provisioning/README.md), the opening and closing of accounts;
[console](services/console/README.md), the pages of staff;
[notification](services/notification/README.md), push, SMS and email messages about applications;
[document](services/document/README.md), the encrypted files, read grants and signed
terms of each application; and [integration](services/integration/README.md), the adapters to
every outside system, which talk to [simulated providers](deploy/local/simulator/README.md). They run
on the local Docker Compose stack with synthetic data. The mobile app is not built; a
[test client](tools/test-client/README.md) plays it.

## Layout

| Path | Content |
|---|---|
| [services/](services/README.md) | Applications, one directory each |
| [knowledge/](knowledge/standards/README.md) | Principles, architecture, patterns, standards and decision records |
| [config/](config/verification/README.md) | Rules and registries of the checks |
| [scripts/](scripts/verify-local.py) | Checks and local delivery |
| [deploy/local/](deploy/local/README.md) | Local Docker Compose stack and delivery |
| [docs/prd/](docs/prd/README.md) | Product Requirements Documents and their [template](docs/prd/TEMPLATE.md) |
| [docs/architecture/](docs/architecture/README.md) | Architecture documents of the PRDs, locked after approval like the PRDs |
| [docs/diagrams/](docs/diagrams/README.md) | Diagrams of the architecture, the data and the use case flows, as PNG images |

Agents must follow the [coding workflow](AGENTS.md) and the
[application instructions](services/AGENTS.md) when writing code.

## Setup

Install the Conventional Commits hook once per clone:

```sh
./scripts/install-hooks.sh
```

GitHub Actions runs every check on each pushed branch and each pull request to `dev` or `main`, except
that the long jobs (image, platform, integration, test quality, SonarQube) run only on those pull
requests, and SonarQube again after the merge. No check runs before a commit
([DEC-009](knowledge/decisions/DEC-009-local-verification-hooks.md)). `dev` and `main` accept only pull
requests whose checks pass, once the [branch ruleset](config/github/README.md) is imported in GitHub. To run
checks by hand, see `python3 scripts/verify-local.py pre-commit --list PATH...`.

The SonarQube job needs the `SONAR_HOST_URL` variable and the `SONAR_TOKEN` secret, and for
SonarQube Cloud `SONAR_ORGANIZATION` and `SONAR_PROJECT_KEY`
([guide](config/sonarqube/README.md)).

## Knowledge

- [Principles](knowledge/principles/01-fundamental-engineering-principles.md) and their
  [verification](knowledge/principles/13-principle-verification.md)
- [Architecture](knowledge/architecture/01-code-architecture.md) and its
  [tests](knowledge/architecture/06-architecture-tests.md)
- [Patterns](knowledge/patterns/11-software-factory-pattern-catalog.md) and their
  [verification](knowledge/patterns/13-pattern-verification.md)
- [Standards](knowledge/standards/README.md) and their
  [verification](knowledge/standards/14-standards-verification.md)
- [Integration tests](knowledge/standards/15-integration-tests.md) and
  [security quality gates](knowledge/standards/16-security-gates.md)
- [Decision records](knowledge/decisions/README.md)
- [Verification follow-ups](knowledge/follow-ups/01-verification-follow-ups.md)

When principles, patterns or standards compete in a concrete task, record the trade-off and ask
the user for the related decision. Reuse existing decisions within their recorded scope.
