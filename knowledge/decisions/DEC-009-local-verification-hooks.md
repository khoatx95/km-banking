# DEC-009: Local verification in Git hooks instead of GitHub CI

## What

Decide how repository verification moves from GitHub Actions to local Git hooks, and whether
GitHub Actions stays as a backstop.

- Status: decided
- Conflict / relationship IDs:
  [STC-042](../standards/13-standard-conflicts.md#testing-and-deployment-constraints) (run every
  test on every commit, constrained by fast feedback);
  [PC-048](../principles/12-principle-conflicts.md) (production-like testing and fast feedback,
  decided for pull-request CI by [DEC-007](DEC-007-integration-tests.md) Q4)
- Opened: 2026-12-04
- Decided: 2026-12-04
- Decision maker: repository owner (user), in the session that asked for local verification hooks
- Supersedes / superseded by: blocking suspended by
  [DEC-012](DEC-012-verification-warning-mode.md) while `config/verification/mode.json` says
  `"warn"`; narrows the CI trigger of [DEC-007](DEC-007-integration-tests.md)
  Q4 and [DEC-004](DEC-004-standards-enforcement.md) to `main`. Amended 2026-12-24: the
  pre-commit hook is removed and CI runs on every pushed branch (see
  [the amendment](#amendment-2026-12-24-no-pre-commit-hook)). Amended 2027-01-01: the long
  jobs run only for `dev` and `main` (see
  [the third amendment](#second-amendment-2027-01-01-long-jobs-only-on-dev-and-main), which replaces
  [the second](#amendment-2027-01-01-no-long-jobs-on-dev) of the same day). Amended again 2027-01-01:
  the long jobs run for pull requests to `dev` and `main`, and those branches change only through a
  pull request whose checks pass (see
  [the latest amendment](#third-amendment-2027-01-01-long-jobs-only-on-pull-requests-merging-only-when-checks-pass))

## Why

The user asked to run verification locally as a pre-commit hook instead of on GitHub.

Today, seven workflows in `.github/workflows/` run on every push and pull request. No Git hook
exists. The job durations for commit `fb85a60` on GitHub runners add up to about 17 minutes when
run one after another. The slowest are:

| Job | Duration |
|---|---|
| Test quality (JaCoCo and PIT) | 222 s |
| Integration evidence gate (Testcontainers, Failsafe) | 165 s |
| ArchUnit | 126 s |
| SonarQube preparation | 70 s |
| Policies, Semgrep, PMD, Maven Enforcer, style, API, Trivy | 36–54 s each |

The rest take 6–32 s each, mostly registry, docs, commit and secret checks.

Every check can run locally. The scripts download pinned scanners through `scripts/tools.py`.
Semgrep and Testcontainers need Docker.

Two repository rules depend on CI:

- The registries define `enforced` as "at least one check fails CI on a violation".
  `scripts/check-principles.py` fails when a gating check is not run by a workflow; the pattern,
  standards and architecture registry checks reuse that rule.
- DEC-007 Q4 decided that integration tests block in pull-request CI.

A hook is weaker than CI in three ways:

- `git commit --no-verify` skips it.
- Cloning does not install it.
- It depends on each machine's tools and Docker.

## Where

`.github/workflows/`, a new hook directory and installer under `scripts/`, the registry
validators (`scripts/check-principles.py` and the registry checks that reuse it), the
verification documents
([principles](../principles/13-principle-verification.md),
[standards](../standards/14-standards-verification.md),
[architecture](../architecture/05-architecture-verification.md)) and `AGENTS.md`.

## When

From the decision on, for the whole repository. Revisit when a second contributor or a release
pipeline needs verification that no local setting can skip.

## How

### Recommendation and questions

**Q1. Split the hooks by speed.**

- `pre-commit` runs the fast checks, chosen by the staged paths. A Markdown-only commit runs the
  docs and registry checks. A Java change adds style, PMD, Semgrep, policies, SQL, API and secrets.
- `commit-msg` checks Conventional Commits.
- `pre-push` runs the slow checks: integration evidence and SBOM, ArchUnit and Maven Enforcer,
  null safety, Trivy, test quality, and SonarQube preparation.

`scripts/install-hooks.sh` sets `core.hooksPath` once per clone.

The alternative runs everything in `pre-commit`, about 15 minutes or more per commit.
Recommendation: yes.

**Q2. Keep GitHub Actions only for `main`.** The workflows run on pull requests to `main` and on
pushes to `main`, not on pushes to `dev`. Daily work is verified by the hooks, and nothing
reaches `main` without a gate that cannot be skipped. `enforced` keeps its meaning, and DEC-007
stands with "pull requests to `main`".

The alternative deletes the workflows. That alternative needs four changes:

- `enforced` becomes "fails a local hook".
- The validators check hook wiring instead of workflow wiring.
- DEC-007 Q4 is superseded.
- A `--no-verify` commit can reach `main` unchecked.

Recommendation: yes.

The SonarQube job keeps failing on `main` until `SONAR_HOST_URL` and `SONAR_TOKEN` are set; the
hook runs `check-quality.py --prepare` when no connection is configured, as today.

### User decision

Answers given on 2026-12-04:

| Q | Answer | Decision |
|---|---|---|
| Q1 | Yes | `pre-commit` runs the fast checks chosen by the staged paths, `commit-msg` checks Conventional Commits, `pre-push` runs the slow checks |
| Q2 | Yes | The GitHub workflows run on pull requests to `main` and pushes to `main` only, not on pushes to `dev`. `enforced` keeps its meaning |

Revision, same day: the user then said "I want to run long verification in pre-commit turn and
nothing in push one". This revises the Q1 answer:

| Q | Answer | Decision |
|---|---|---|
| Q1 (revised) | All in `pre-commit` | `pre-commit` runs every check the staged paths select. The slow tier runs only after the fast tier passes. `commit-msg` checks Conventional Commits. No `pre-push` hook exists |

Consequences of the revision:

- A commit that changes a service waits for the build, the integration tests, ArchUnit, PIT and
  SonarQube preparation.
- The full-history secret scan and the pushed-range commit check no longer run locally. The
  staged scan and `commit-msg` cover each new commit, and CI on `main` runs both full checks.

Conditions:

- A missing tool or Docker fails the hook, as in CI.
- The SonarQube publishing job defaults to `main` (`SONAR_BRANCH`). Its old default, `dev`, would
  have skipped the job silently, because CI no longer runs on `dev`.
- The workflows also keep a manual trigger (`workflow_dispatch`) to run CI on any branch.

#### Shared service build (2026-12-05)

A commit that changed a service took about 25 minutes: the integration evidence, test quality and
SonarQube checks each built the service and ran its tests, because the ArchUnit build cleans it
in between. On 2026-12-05 the user answered **yes** to "Should the hook build and test each
service once?":

- When two or more of those checks are selected, the hook first builds each service once. That
  is the service's architecture build (`clean process-classes`), then its test-quality build
  (`verify` and PIT), which covers the other checks' build commands.
- The checks receive the build's stamp in `KBI_PREBUILT_SERVICES`
  (`scripts/prebuilt_services.py`). They skip their own build, and every report or class file
  they read must be newer than the build's start. A missing or older one fails the check.
- A failed service build skips the slow checks, as a failed fast tier does.
- The hook's PMD and ArchUnit checks write their reports under `build/reports/hooks`, and the hook
  records their exit codes for the run (`KBI_HOOK_RESULTS`). The SonarQube check copies those
  reports and uses the recorded exit codes instead of running PMD and ArchUnit again, when the
  reports were written during this run (asked as Q2 on 2026-12-05, answered yes).
- CI does not set these variables, so every check there still builds and runs itself.

#### Reuse of a passing run (2026-12-05)

Verifying a finished change and then committing it ran the same checks twice on the same
content, about 20 minutes each time. On 2026-12-05 the user answered **yes** to "Should the hook
skip checks that already passed for exactly the same content?":

- A `pre-commit` run in which every check passed records a fingerprint in `build/reports/hooks/last-pass.json`: the
  staged tree (`git write-tree`), the names of the checks it ran, and whether SonarQube ran in
  full or only prepared.
- A run is recorded, and a record reused, only when the working tree equals the staged tree and
  has no untracked files, because the checks read the working tree. A run whose content changed
  while it ran is not recorded.
- A later run with the same fingerprint within six hours prints "Already verified" and skips the
  checks. A different tree, an unstaged or untracked file, other checks, another SonarQube mode,
  an older record, or a failed run means a full run. So does a run with a warning (DEC-012):
  until 2026-12-23 such a run was recorded too, although its checks had failed or not run.
- The six-hour limit bounds what the fingerprint cannot see: tool, image and server changes.
- CI is unchanged and always runs every check.

#### Disk and time limits (2026-12-23)

On 2026-12-23 the disk filled during the deployed tests. Docker stopped answering, and
`docker compose down` waited for more than five hours without output. The user asked to stop the
run and to "prevent it from happening in the future". `scripts/resource_guard.py` now applies:

- A check that needs Docker starts only with 5 GB free (`KBI_MIN_FREE_GB`) and a Docker that
  answers within 20 seconds. `scripts/test-deployed.py` requires the same when run directly.
- A running Docker check is stopped when less than 1 GB is free.
- The hook stops any check after one hour (`KBI_CHECK_TIMEOUT`, seconds), with every process the
  check started. A Docker command of `scripts/deliver-local.py` and of the deployed tests' stack
  has 30 minutes.
- The deployed tests remove a throwaway stack that an interrupted run left behind.

A check that is not run or is stopped has failed, so it is a warning in warning mode (DEC-012) and
never a pass. The numbers are defaults chosen with this change, not measured limits.

### Amendment (2026-12-24): no pre-commit hook

On 2026-12-24 the user said "Do not run pre commit on local any more, instead run it on github
as well". This replaces the revised Q1 answer and the Q2 answer:

- There is no pre-commit hook. No check runs before a commit or on push, and agents do
  not run the pre-commit verification locally.
- The eight workflows run on every pushed branch, besides pull requests to `main` and
  `workflow_dispatch`. Tag pushes run nothing.
- To keep what the hook checked: the SonarQube job runs on every pushed branch unless the
  `SONAR_BRANCH` variable names one; the PRD immutability check compares a push with the commit
  before it; the SQL job fetches the release tags.

Kept, as choices of this change and not of the user's words: the `commit-msg` hook, which is not
a pre-commit check; `scripts/verify-local.py` for runs by hand; and the targeted checks
`AGENTS.md` asks an agent to run for the files it changes. The shared build, reuse of a passing
run and the disk and time limits above now apply only to runs by hand.

Consequences:

- A finding is reported after the push. A committed secret is already on GitHub when the scan
  sees it; rotate it.
- GitHub runs all eight workflows on each push, which uses more runner minutes.
- A check needs its secrets on GitHub: SonarQube needs `SONAR_HOST_URL` and `SONAR_TOKEN`; a
  local Keychain token is not used there.

### Amendment (2027-01-01): no long jobs on dev

Replaced the same day by the amendment below; only its table of long jobs still applies.

On 2027-01-01 the user first said "Keep long ci checks only on dev and main", then interrupted and
said "Keep long ci checks on branches excluding dev". Asked which of the two applies, the user
answered "All except dev". A push to `dev` runs only the short jobs; a push to any other branch
runs every job.

| Workflow | Long jobs, skipped by a push to `dev` |
|---|---|
| Delivery verification | `image`, `platform` |
| Integration verification | `evidence` |
| Principle verification | `test-quality` |
| Centralized quality | `analysis-build`, `sonarqube` (which needs it) |

Chosen with this change, not the user's words: "long" means the jobs above. On commit `b7ed692`
their slowest group took 9 to 20 minutes (`sonarqube` itself 2, after `analysis-build`), and every
other job at most 5. Pull requests to `main`, one from `dev` included, and a manual run
(`workflow_dispatch`), one on `dev` included, are not a push and keep the long jobs, except that
SonarQube still leaves out pull requests.

Consequences:

- A push to `dev` is not checked by integration tests, image and deployed-service tests, the
  platform test, test quality or SonarQube, although its workflows pass. A merge into `dev` gets
  those checks only with a pull request to `main`, a push to `main` or a manual run.
- `SONAR_BRANCH` set to `dev` publishes only from a manual run.

### Second amendment (2027-01-01): long jobs only on dev and main

Later on 2027-01-01 the user said "Keep long ci checks only on dev and main for all actions like
create mr, push, ...". This replaces the "All except dev" answer above. The long jobs in the table
run only for `dev` and `main`, whatever the event; every other job still runs on every pushed branch.

| Event | Long jobs run when |
|---|---|
| Push | the pushed branch is `dev` or `main`; a merge into either is such a push |
| Pull request to `main` | its source branch is `dev` |
| Manual run (`workflow_dispatch`) | it is started on `dev` or `main` |

Chosen with this change, not the user's words: a pull request counts as its source branch, so
opening one from a feature branch does not start the long jobs. SonarQube still leaves out every
pull request.

Consequences:

- A feature branch gets no integration tests, image and deployed-service tests, platform test, test
  quality or SonarQube on GitHub, although its workflows pass. Those findings appear only after the
  merge into `dev` or `main`; to see them earlier, run the checks by hand.
- This narrows [DEC-007](DEC-007-integration-tests.md) Q4: integration tests no longer block a pull
  request to `main` unless it comes from `dev`. GitHub reports a skipped job as successful, so
  making it a required status check does not change that.
- `SONAR_BRANCH` must be `dev` or `main`; with another name nothing is published.

### Third amendment (2027-01-01): long jobs only on pull requests, merging only when checks pass

Later on 2027-01-01 the user said "Only keep long ci checks on mr to dev and main. Forbid merging
once checks are not done", then "Force Code only go in dev and main via mr". This replaces the event
table of the second amendment.

SonarQube never ran on a pull request, so that its token was not sent to pull request code. Asked
how it should work now, the user chose "PR check + publish" over running only after the merge.

| Event | Long jobs that run |
|---|---|
| Pull request to `dev` or `main`, from any branch | all |
| Push to `dev` or `main` (a merge) | `analysis-build` and `sonarqube`, which publish the branch |
| Any other push, and a manual run (`workflow_dispatch`) | none |

- A repository ruleset ([config/github](../../config/github/README.md)) allows changes to `dev` and
  `main` only through a pull request, blocks the merge until the checks pass, and forbids force
  pushes and deletion, for administrators too.
- Each workflow ends in a `gate` job that needs every other job. The ruleset requires those eight
  `merge gate (<workflow>)` checks, not the job names, which repeat between workflows and change with
  the number of service groups. On a push the job has another name, so it cannot satisfy a pull
  request.

Chosen with this change, not the user's words: no approval is required, because the repository has
one owner; a branch need not be up to date with its base before the merge; and workflows run on pull
requests to `dev` as well as `main`.

Consequences:

- The ruleset applies only after an administrator imports it in GitHub. Until then nothing blocks a
  merge or a direct push.
- `SONAR_TOKEN` is available to the pull request code of every branch in this repository. GitHub
  withholds it from forks, so a pull request from a fork cannot pass.
- A feature branch gets the long checks only once it has a pull request to `dev` or `main`.
- Integration tests block every pull request to `dev` and `main` again, which restores
  [DEC-007](DEC-007-integration-tests.md) Q4.
- SonarQube still needs `SONAR_BRANCH` unset, or `dev` or `main`, to publish after a merge. A
  Community Build cannot analyze pull requests, so the gate fails there
  ([DEC-013](DEC-013-factory-rules.md) K18 selects SonarQube Cloud).

## Trade-offs

Running the checks on GitHub keeps commits fast and applies to every clone, but a finding is reported
only after the push and each push uses runner minutes.

## Anti-patterns

- Calling a check `enforced` when only a run by hand performs it.
- Reading a run by hand as a substitute for the workflow results of the pushed branch.
- Skipping a check when Docker or a scanner is missing; a missing tool is a failure.

## Verification

`scripts/test-hooks.py` checks that only the `commit-msg` hook exists, that every workflow runs on
every pushed branch and on pull requests to `dev` and `main`, that the long jobs and no other have the
conditions of the third amendment, that the ruleset file requires exactly the gate job of every
workflow, and that CI and the runner run the same checks. Whether GitHub enforces the ruleset is
checked in GitHub: **Settings → Rules → Rulesets**. `python3 scripts/test-commits.py`
covers the `--message` mode, and `scripts/check-docs.py` passes.
