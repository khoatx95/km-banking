# DEC-038: Waiting lists, blocklist check, export and speed of the staff console

## What

Four choices of the user for the audit, legal hold and blocklist screens of
[PRD-004](../../docs/prd/PRD-004-onboarding-channels.md).

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2026-12-30
- Decided: 2026-12-30
- Decision maker: repository owner (user)
- Supersedes / superseded by: none; extends the row "Change of the blocklist" of
  [DEC-028](DEC-028-screening-choices.md)

## Why

A legal hold and a blocklist each need a second person. `audit` shows a hold request only by its ID,
and `screening` cannot show a proposed list. `screening` stores only keyed hashes, so the approver
cannot read the numbers either, and a wrong number in a list of the right size would go unnoticed.

Claude first wrote its own answers into the draft of PRD-004. The user asked to make these choices
themselves.

## Where

`console`, the legal hold operations of `audit` and the blocklist operations of `screening`.

## When

Release 0.2.0. Revisit when auditors must hand over evidence as a file, or when the compliance team
cannot give the approver a copy of the list that does not come from the proposer.

## How

### Recommendation and question

Claude asked four questions with the options below. The user chose the recommended option each time.

| Question | Choice | Other options offered |
|---|---|---|
| How does the second person find what to approve? | `audit` and `screening` each get a list of what waits | Pass the ID by hand; list legal holds only; leave both out |
| What does the approver of a blocklist check? | The approver uploads their own copy, and `screening` approves only if both match | Counts only; last 4 digits; full numbers |
| Can an auditor export search results? | No export in this release | One application as CSV; any search as CSV |
| How fast do the audit search and the waiting lists show? | Within 2 seconds at p95 | 1 second; no target |

### Conditions of the blocklist check

- `screening` compares keyed hashes, so it still stores no readable number, as
  [SAD-001](../../docs/architecture/SAD-001-onboarding-core.md#versioned-policies) requires.
- The approver's copy must come from the original source. A copy from the proposer has the same mistake.
  Software cannot check where a copy came from.
- The approval operation of `screening` needs a body that it does not have today. This breaks its
  current contract, which [DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md) covers.

### User decision

On 2026-12-30 the user wrote that these are their choices and not Claude's, and asked to be asked again.
They then answered: "Add both lists", "Upload the file again", "No export" and "2 seconds". They gave
no further reasons.

### Approved breaking change

The approver's copy makes the body of `POST /v1/blocklist-imports/{importId}/approval` required, which
breaks the contract of `screening`. [SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md),
approved by the user, keeps the contract at version 1, because `console` is its only caller, and enters
the change in the [list of approved breaking changes](../../config/spectral/breaking-changes.json)
([DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md)). The entry covers only these two
revisions of the document:

```api-breaking-change
{
  "document": "screening/api/openapi.yaml",
  "baseSha256": "00201e7b5fa29bc5f017a412d6ee0df54faa7e16a2e436aa2725b2f94a6c53d6",
  "sha256": "4725b52f204716bacfd2a4aad8273134d56612a93b4f91d95a3ac1a88f770222",
  "decision": "knowledge/decisions/DEC-038-staff-console-choices.md"
}
```

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | Nothing waits unseen; a wrong number is found when the copies differ; no copy of the audit log leaves through the console | Two finished services change; one more step for the approver; no evidence file for auditors | PRD-004 FR-020 to FR-026, NFR-007 |
| Counts only | One step less | A wrong number with a correct count goes into force | Two-person approval without a check of the content |
| Readable numbers for the approver | A check by eye | Readable data about listed people is stored | SAD-001 unmet |

## Anti-patterns

- The proposer sending their file to the approver.
- Approving without a copy, or showing the approver which numbers differ.
- Storing either file, or writing a number to a log or an error.

## Verification

- PRD-004 AC-018 to AC-022 describe the tests. Nothing is built yet, so none has run.
- `python3 scripts/check-prd.py` and `python3 scripts/check-docs.py` check the documents.
