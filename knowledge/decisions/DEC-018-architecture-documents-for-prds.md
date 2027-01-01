# DEC-018: Architecture documents for PRDs and their immutability after approval

## What

Each product requirements document (PRD) gets an architecture document, and an approved architecture
document can no longer be changed, exactly like an approved PRD
([DEC-014](DEC-014-prd-immutability-and-decision-renumbering.md)).

- Status: decided
- Conflict / relationship IDs: none (governance strengthening authorized directly by the
  repository owner)
- Opened: 2026-12-28
- Decided: 2026-12-28
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

A PRD says what a feature has to do. Without a document that says how the services meet it, each
service would settle shared questions, such as retries and event names, on its own. An architecture
that changes silently after approval no longer matches what was reviewed.

## Where

- `docs/architecture/SAD-NNN-short-slug.md`, one current document per PRD, and its
  [template](../../docs/architecture/TEMPLATE.md).
- `scripts/check-sad.py`, `scripts/test-sad.py`, `config/schemas/sad.schema.json`,
  `config/conftest/policy/sad.rego` and `config/sad/`.
- The general documents under [knowledge/architecture](../architecture/02-application-architecture.md)
  are standards for all services. They are not covered by this record.

## When

From 2026-12-28 on, for every PRD that is `approved`. A document is locked from the commit that sets
its status to `approved`.

## How

### User decision

On 2026-12-28 the user instructed: "Architectural documentation for prds" and "Constraint doc can not be
updated after approved as prd as well". This is applied as:

1. An architecture document exists for each of PRD-001, PRD-002 and PRD-003.
2. An approved architecture document cannot be modified, renamed or deleted. A change is a new document
   with `supersedes: [SAD-NNN]`.
3. The only exception is the one that PRDs have: a transition bound to the exact SHA-256 digests in
   `config/sad/amendments.json`, repeated in a `sad-amendment` block of a decided record.

The user did not choose the following details. They follow the existing PRD conventions and can be changed
until the first document is approved:

- the identifier `SAD` (software architecture document), because `ARCH-NNN` already names architecture rules;
- the twelve sections and the frontmatter;
- a coverage table that names every `FR` and `NFR` of the PRD;
- approval only when the PRD is approved, no question is open and every related decision is decided.

## Trade-offs

| Choice | Benefits | Costs and risks |
|---|---|---|
| Locked after approval | The reviewed architecture stays the reference | A small correction needs a new document or a decided amendment |
| One document per PRD | Each requirement has one place that explains it | Shared mechanisms are described once and linked from the others |
| Same gate as PRDs | One implementation to test | A defect in the gate affects both document types |

## Anti-patterns

- Editing an approved architecture document in place, or moving its status back to `draft`.
- Approving a document while a decision that it depends on is pending.
- Copying requirement texts from the PRD instead of naming their IDs.

## Verification

- `python3 scripts/check-sad.py` checks the documents and compares approved ones with the base commit.
- `python3 scripts/test-sad.py` shows that a changed, deleted or reopened approved document fails, and that a
  bound amendment passes only for its exact content.
- Limit, the same as for PRDs: CI compares a push with the commit before it, and a pull request with its base
  branch. When a push with a violation fails, that failure has to be fixed; the next push is compared with
  the violating commit.
- Whether the architecture is sound stays a review question.
