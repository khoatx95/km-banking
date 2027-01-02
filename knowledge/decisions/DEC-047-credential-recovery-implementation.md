# DEC-047: Implementation choices of the credential recovery

## What

Choices that building release 0.3.0 needs and that
[PRD-005](../../docs/prd/PRD-005-credential-recovery.md) and
[SAD-005](../../docs/architecture/SAD-005-credential-recovery.md) leave open.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2027-01-02
- Decided: 2027-01-02
- Decision maker: chosen by Claude while building, under the user's instruction of 2027-01-02 to build 0.3.0
- Supersedes / superseded by: supersedes the `CHIP` file of [DEC-030](DEC-030-ekyc-choices.md) and closes its gap on
  FR-023

## Why

SAD-005 says that the `CHIP` file holds the security object and the unchanged bytes of each data group, and that `ekyc`
compares their hashes with the signed ones. It does not say how the file is encoded, what the synthetic data groups of
the local stack hold, or which reason codes a failed check has.

## Where

`services/integration/`, `services/ekyc/`, `services/review/`, the provider simulator and the test client.

## When

Release 0.3.0 in the local stack, with synthetic data. The content of the data groups and of the security object must be
decided again when the mobile app reads a real card.

## How

### Recommendation and questions

No question was open for the user. The tables hold what Claude chose; the user can change any of them.

### Chip data

| Topic | Choice | Reason |
|---|---|---|
| `CHIP` file | JSON with `securityObject` (Base64) and `dataGroups`, an object from the group number to the Base64 of its bytes | SAD-005 Chip data |
| Data groups read | Group 2 holds the bytes of the portrait file, group 13 the JSON with the card and personal data that the file held before | Both are enough for the checks. A real card encodes them as the national specification says |
| Signed hashes | `integration` returns `hashAlgorithm` and `dataGroups` with each `number` and `hash` in hexadecimal, on the existing chip verification | One call; the contract only gains fields |
| Synthetic security object | Base64 of JSON with `hashAlgorithm` and `dataGroups`; the simulator returns its content and checks no signature | No test certificate authority is needed to exercise `ekyc` |
| Algorithms | SHA-256, SHA-384 and SHA-512. Any other one counts as not authentic | SHA-1 is weak |
| File without data groups | Counts as a missing capture | SAD-005 |
| A chip that is not authentic or was changed | Nothing of the file is used: no further provider call, no customer data and no scores | SAD-005: data only from groups that passed |
| Reason codes | `chip-not-authentic`, `chip-data-changed` (a group that differs, is unsigned or is missing), `portrait-not-from-chip` | The app can ask for the right capture |
| Identity shown to reviewers | `review` reads group 13, and the older file as it was | Cases opened before the change stay readable |

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| The choices above | A changed field or portrait under a genuine security object is seen | The synthetic encoding differs from a real card, so the app and a real provider need their own parsing | PRD-001 FR-023, PRD-005 FR-011 for the local stack |
| Encode real ICAO 9303 structures now | Closer to a card | The Vietnamese group 13 has no public specification here, and no app produces either form | Would add code that nothing real can verify |

## Anti-patterns

- Reading a field from a data group before its hash has matched.
- Treating the synthetic security object as proof of anything: it is not signed.
- Launching with real cards without the parsing of their data groups and a real signature check.

## Verification

- `./mvnw --batch-mode verify` in `services/ekyc` tests a changed number, name and portrait, a missing group, a swapped
  portrait file and a file without data groups.
- The same in `services/integration` and `services/review` tests the returned hashes and both file forms.
- `node --test` in `tools/test-client` tests the files that the test client uploads.
