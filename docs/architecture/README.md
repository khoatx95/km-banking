# Architecture documents of the PRDs

Each approved [PRD](../prd/README.md) has one architecture document here that says how the services meet
its requirements. Rules for all services are in
[knowledge/architecture](../../knowledge/architecture/02-application-architecture.md).

## Documents

| Document | PRD | Scope | Status |
|---|---|---|---|
| [SAD-001](SAD-001-onboarding-core.md) Onboarding Core Architecture | [PRD-001](../prd/PRD-001-onboarding-core.md) | Orchestrator, nine capability services, commands, timers and compensation | approved |
| [SAD-002](SAD-002-integration-adapters.md) Integration Adapters Architecture | [PRD-002](../prd/PRD-002-integration-adapters.md) | Adapter isolation, outcomes, callbacks and provider change | approved |
| [SAD-003](SAD-003-data-platform.md) Onboarding Data Platform Architecture | [PRD-003](../prd/PRD-003-data-platform.md) | Outbox, inbox, encryption, audit chain, retention and erasure | approved |
| [SAD-004](SAD-004-onboarding-channels.md) Onboarding Channels Architecture | [PRD-004](../prd/PRD-004-onboarding-channels.md) | Gateway, app backend, staff console, acceptance of the terms and waiting lists | approved |
| [SAD-005](SAD-005-credential-recovery.md) Credential Recovery Architecture | [PRD-005](../prd/PRD-005-credential-recovery.md) | Suspension, recovery workflow in `identity`, chip check, messages and replacement of the credentials | in-review |

The documents apply [DEC-019](../../knowledge/decisions/DEC-019-onboarding-platform-choices.md), SAD-004 also
[DEC-039](../../knowledge/decisions/DEC-039-channel-platform-choices.md), and SAD-005 also
[DEC-045](../../knowledge/decisions/DEC-045-credential-recovery-choices.md) and
[DEC-046](../../knowledge/decisions/DEC-046-credential-recovery-risks.md).

## Lifecycle

1. Copy [TEMPLATE.md](TEMPLATE.md) to `SAD-NNN-short-slug.md` with status `draft`.
2. Keep the twelve sections in order, and name every `FR` and `NFR` of the PRD in the coverage table.
3. Set `in-review` when the PRD is approved and reviewers are named.
4. Set `approved`, with `approvers` and `approved_at`, when no question is open and every related decision is
   decided. Update the table above in the same change.
5. **An approved document is never edited, renamed or deleted**, like an approved PRD
   ([DEC-018](../../knowledge/decisions/DEC-018-architecture-documents-for-prds.md)). To change the
   architecture, add a new document with `supersedes: [SAD-NNN]`.

Run `python3 scripts/check-sad.py` before a commit. The checks are listed in
[config/sad/README.md](../../config/sad/README.md).
