# Product Requirements Documents (PRDs)

Store repository-level Markdown PRDs here as `PRD-NNN-short-slug.md` (for example,
`PRD-001-order-cancellation.md`). Service-specific PRDs may also live at `services/<name>/PRD.md`
or `services/<name>/prd/PRD-NNN-short-slug.md`.

## Documents

| PRD | Scope | Status |
|---|---|---|
| [PRD-001](PRD-001-onboarding-core.md) Onboarding Core | The orchestrator and the nine services it directs | approved |
| [PRD-002](PRD-002-integration-adapters.md) Integration Adapters | National ID, eKYC vendor, watchlists, telco, core banking, e-signature, push and email | approved |
| [PRD-003](PRD-003-data-platform.md) Onboarding Data Platform | PostgreSQL, Kafka, encrypted object store and the audit log | approved |
| [PRD-004](PRD-004-onboarding-channels.md) Onboarding Channels | Gateway, mobile app backend, staff console and acceptance of the terms | approved |
| [PRD-005](PRD-005-credential-recovery.md) Credential Recovery | Blocking and replacing a lost device or passkey after the account is open | approved |

The architecture that meets each approved PRD is in [docs/architecture](../architecture/README.md).

## Authoring workflow

1. Copy [TEMPLATE.md](TEMPLATE.md) to `docs/prd/PRD-NNN-short-slug.md`.
2. Update the YAML frontmatter (`id`, `title`, `status`, `owner`, `security_impact`,
   `data_classification`, and lifecycle fields as the document moves from `draft` to `in-review`
   and `approved`).
3. Keep the nine canonical second-level sections in order, assign unique `FR-###`, `NFR-###`, and
   `AC-###` identifiers, and link every `FR-###` to at least one `AC-###`.
4. Run `python3 scripts/check-prd.py` (GitHub Actions also runs it on every pushed branch).

See [config/prd/README.md](../../config/prd/README.md) for the full list of deterministic checks.
