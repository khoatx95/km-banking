# Verification mode

[mode.json](mode.json) says how the verification runners treat a failed check
([DEC-012](../../knowledge/decisions/DEC-012-verification-warning-mode.md)):

| Mode | `commit-msg` hook and `scripts/verify-local.py` | CI workflows | Local delivery (`scripts/deliver-local.py`) |
|---|---|---|---|
| `block` (current) | A bad commit message stops the commit; a run by hand fails, and its slow tier waits for the fast one | A failed step fails the workflow | A failed image check, deployed test or signature check stops the delivery |
| `warn` | A bad commit message only warns; a run by hand runs every selected check and reports failures as warnings | Steps pass and annotate the failure as a warning | The delivery goes on; an unhealthy deployment is still rolled back |

The check scripts themselves always exit non-zero on a finding, in both modes. Registry entries
keep their states: `enforced` means the check runs and is evaluated; while the mode is `warn`, its
gate only warns (DEC-012 Q3). While the mode is `warn` the staged secret scan warns too (DEC-012 Q1):
do not commit secrets because nothing stops it. The mode was `block` again from 2026-12-24 (DEC-012,
third amendment).

No history of results is kept (DEC-012, amended 2026-12-16): a warning appears in the hook's or
runner's output, as a GitHub Actions annotation and in the delivery output, and nowhere else.

## Parallel groups in CI

The slow checks that work service by service run in parallel jobs, each on one group of the services
([service_groups.py](../../scripts/service_groups.py)):

| Workflow | Job | Groups |
|---|---|---|
| Delivery verification | `image`: image checks and deployed-service tests | 6 |
| Integration verification | `evidence`: integration evidence and SBOMs | 4 |
| Principle verification | `test-quality`: JaCoCo and PIT | 4 |
| Centralized quality | `analysis-build`: builds for the one SonarQube analysis | 4 |

The services, sorted by name, are dealt out in turn, so a new service joins a group without a
change to any workflow. To change the number of groups of a job, edit its `matrix.group` list,
numbered from 1. Without `--group` a check covers every service, as in a run by hand. A failed group
does not cancel the others. Job names carry the group, for example `image (3)`, so a required status
check names each group.

## Switching back

Set `"mode": "block"` in [mode.json](mode.json) with a decision that supersedes DEC-012, and fix
or decide every open warning first: blocking resumes on the next commit.

## Verification

```sh
python3 scripts/test-verification-mode.py      # the mode, results and the CI wrapper
python3 scripts/test-hooks.py                   # the hooks in both modes
python3 scripts/test-deliver-local.py           # delivery in both modes
python3 scripts/test-restore-drill.py           # the restore drill delivery runs
python3 scripts/test-service-groups.py          # the parallel CI groups and the analysis builds
```
