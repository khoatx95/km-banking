# Branch protection for `dev` and `main`

[branch-ruleset.json](branch-ruleset.json) makes a pull request the only way into `dev` and `main`,
and blocks its merge until every check has passed
([DEC-009](../../knowledge/decisions/DEC-009-local-verification-hooks.md)).

**The file does nothing until a repository administrator imports it.** In GitHub: **Settings →
Rules → Rulesets → New ruleset → Import a ruleset**, choose the file, then **Create**.

| Rule | Effect |
|---|---|
| Require a pull request | No direct push to `dev` or `main`. No approval is required, so a sole owner can merge |
| Require status checks | The eight `merge gate (<workflow>)` checks must pass; a missing, running, failed or cancelled one blocks the merge |
| Block force pushes and deletion | Neither branch can be rewritten or deleted |
| Empty bypass list | The rules apply to administrators too |

Each workflow ends in a `gate` job that passes only when every other job of that workflow passed.
On a pull request a skipped job also fails it. `scripts/test-hooks.py` fails when the gates and the
ruleset disagree. After a change to the file, edit or re-import the ruleset in GitHub.

A pull request from a fork gets no `SONAR_TOKEN`, so its SonarQube job fails and it cannot merge.
Push the branch to this repository instead.
