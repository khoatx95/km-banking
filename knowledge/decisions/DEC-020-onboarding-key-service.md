# DEC-020: Software key service of the local stack

## What

Which software key service holds the audit signing key and, later, wraps the data keys of `document`, and
when that product is chosen.

- Status: decided
- Conflict / relationship IDs: none (a product choice behind a port that is already decided)
- Opened: 2026-12-29
- Decided: 2026-12-29
- Decision maker: chosen by Claude under the repository owner's (user) delegation
- Supersedes / superseded by: changes the condition of [DEC-017](DEC-017-onboarding-data-protection.md) that
  the product is chosen when the `document` service is built. The rest of DEC-017 stands

## Why

- `audit` signs the latest hash of its log with a KMS/HSM key every 24 hours (PRD-003 FR-018).
  [SAD-003](../../docs/architecture/SAD-003-data-platform.md#building-blocks) builds `audit` before every
  onboarding service, long before `document`. Waiting for `document` would block the signing and verification
  of `audit`.
- The local stack may use a software key service with the interface of a KMS: wrap, unwrap, sign, verify and a
  new key version (PRD-003 FR-011, FR-014).

## Where

`deploy/local/compose.yaml`, the key service outbound port of `audit` and its adapter, and later `document`.
No hosted environment is chosen, so the product of a hosted environment stays open (DEC-017).

## When

For release 0.1.0 and the local stack. Revisit when a hosting environment is chosen.

## How

### Recommendation and question

- **A: OpenBao with its Transit engine (recommended).** A maintained fork of Vault under the MPL 2.0 license.
  Transit wraps, unwraps, signs and verifies with versioned keys that never leave the service, and rotates them.
  It also runs as one container with persistent storage, and its HTTP API is close to the one of Vault.
- **B: HashiCorp Vault.** The same interface. Its license (BSL 1.1) restricts use, which the license gate would
  have to accept.
- **C: a small key service of this repository.** No new image. It is own cryptographic code that has to be
  maintained and reviewed, for one of the most sensitive parts of the system.
- **D: a KMS emulator such as LocalStack KMS.** Its API is the one of a cloud that may not be chosen, and its
  keys are not designed to persist.

### User decision

On 2026-12-29 the user answered "Go ahead for all with your suggestion then record your decisions" to the
suggestion to choose the key service now instead of with `document`. The user did not name a product. Claude
chose **A, OpenBao**. The user can change it; the port keeps the rest of the design unchanged.

Conditions:

- Keys are Ed25519 for signatures and AES-256-GCM for wrapping, created in Transit and never exported.
- The callers authenticate with AppRole and may only use their own keys: `audit` signs and verifies, and later
  `document` wraps and unwraps.
- The server uses TLS with a certificate of the local certificate authority, and persistent storage. It unseals
  itself with a key that delivery keeps in the macOS Keychain.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A: OpenBao | Open license, KMS-like interface, key versions | A smaller ecosystem than Vault; one more container | FR-011, FR-014, FR-018 |
| B: Vault | Widest use | Restrictive license | Same |
| C: own service | No new image | Own cryptographic code | FR-018 with more review work |
| D: KMS emulator | Cloud-like API | Binds to one cloud; no persistence | FR-018 unmet after a restart |

## Anti-patterns

- Running the key service in development mode, whose keys are lost on restart and make signatures unverifiable.
- Exporting a key, or giving a caller a token that can use the keys of another service.
- Treating a software key service as an HSM for real customer data.

## Verification

- `python3 scripts/check-docs.py` checks this record and its index row.
- The integration tests of `audit` sign and verify through a real OpenBao container, and fail when a signature
  or a hash is changed.
