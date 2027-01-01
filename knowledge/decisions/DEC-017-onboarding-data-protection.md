# DEC-017: Onboarding data protection and retention

## What

Three choices for the restricted data of digital onboarding: access to the Kafka broker, encryption
of identity images and their keys, and how long onboarding and audit records are kept.

- Status: decided
- Conflict / relationship IDs: [STC-018](../standards/13-standard-conflicts.md#how),
  [STC-019](../standards/13-standard-conflicts.md#how),
  [STC-026](../standards/13-standard-conflicts.md#how),
  [PC-022](../principles/12-principle-conflicts.md), [PC-024](../principles/12-principle-conflicts.md),
  [PC-046](../principles/12-principle-conflicts.md), [PC-059](../principles/12-principle-conflicts.md),
  [PAT-015](../patterns/12-pattern-conflicts.md)
- Opened: 2026-12-28
- Decided: 2026-12-28
- Decision maker: repository owner (user)
- Supersedes / superseded by: Q1 replaces
  [DEC-010](DEC-010-event-contracts-and-broker.md) Q5, and Q3 replaces the audit period of
  [DEC-013](DEC-013-factory-rules.md#rules) K11 Q13f for onboarding records only

## Why

Onboarding stores identity documents, chip data, face images and screening results. Two existing
decisions name this as their point of review:

- DEC-010 Q5 leaves the broker without authentication, to be revisited when a publishing service
  exists. Onboarding services publish events, and the audit log relies on who published them.
- DEC-013 K11 Q13f keeps audit events for 1 year "until obligations are known".

The obligations below come from secondary sources found on 2026-12-28. The primary texts could not
be opened, so **compliance has to confirm each one** before any real customer data is stored:

| Obligation | Reported source |
|---|---|
| Customer identification records are kept for 5 years from the end of the transaction, the account closing date or the reporting date | Article 38 of Law 14/2022/QH15, [as republished](https://chiakhoaphapluat.vn/luat-phong-chong-rua-tien-2022/) |
| Identification data collected during electronic account opening is stored in full | Article 16 of Circular 17/2024/TT-NHNN, amended by [Circular 25/2025/TT-NHNN](https://thuvienphapluat.vn/van-ban/Tien-te-Ngan-hang/Circular-25-2025-TT-NHNN-amendments-to-Circular-17-2024-TT-NHNN-674044.aspx) |
| A personal data breach is notified within 72 hours, to the affected people too when biometric data is involved | Law 91/2025/QH15 and Decree 356/2025/ND-CP, [as summarized](https://mocongty.net/nghi-dinh-356-2025-bao-ve-du-lieu-ca-nhan/) |

## Where

- [PRD-003](../../docs/prd/PRD-003-data-platform.md), and the audit and retention parts of
  [PRD-001](../../docs/prd/PRD-001-onboarding-core.md) and
  [PRD-002](../../docs/prd/PRD-002-integration-adapters.md).
- `deploy/local/compose.yaml` (broker, object store and key service).

## When

Applies to every service that handles onboarding data. The broker of the local stack stays without
authentication until the first publishing service is added; that change implements Q1. No environment
holds real customer data. Revisit when the hosting
environment is chosen or a listed law or circular changes.

## How

### Recommendation and question

**Q1. How do services authenticate to Kafka?**

- **A: TLS, one SCRAM identity per service and per-topic access rules, in the local stack too
  (recommended).** Tests run against the same access rules as production.
- **B: the same, but only in hosted environments.** The local stack stays simple, and access errors
  appear only after deployment.
- **C: keep the broker without authentication.** Any service on the network can publish an audit or
  approval event.

**Q2. How are identity images encrypted, and who holds the keys?**

- **A: envelope encryption in the `document` service, with one data key per application wrapped by
  a key in an HSM-backed key service (recommended).** The object store holds only ciphertext, so its
  vendor can change. Destroying one data key erases one applicant's images, in backups too.
- **B: server-side encryption by the object store with the same key service.** Less code. The store
  sees plaintext, and erasing one applicant means deleting every copy of each object.

Under either option, the hosting environment decides the product: a cloud key service, or an HSM
that the bank runs. Personal data transferred abroad has its own obligations, so the location
matters.

**Q3. How long are onboarding records kept?**

| Record | Proposed period |
|---|---|
| Approved application: identity data, images, chip data, signed terms, audit entries | 1,827 days (5 years with leap days) after the account is closed |
| Rejected application, or one that failed after a decision | 1,827 days after the decision |
| Draft that expired or was cancelled before a decision | 30 days, then erased; the audit entries without personal data stay |
| Events in Kafka topics | 7 days |

- **A: the table above (recommended).** Records under a legal hold are not erased.
- **B: the table, but with face images erased 90 days after approval.** Holds less biometric data.
  It needs compliance to confirm that the images are not part of the required identification record.
- **C: keep 1 year for audit events.** Shorter than the reported obligation.

Question: do you accept option A for Q1, Q2 and Q3, and in which environment will the platform be
hosted?

Work that can proceed meanwhile: schemas, contracts, the audit entry format, and a retention job
that takes its periods from configuration.

### User decision

On 2026-12-28 the user decided:

- **Q1: A**, TLS, one SCRAM identity per service and per-topic access rules, in the local stack too.
- **Q2: A**, envelope encryption in the `document` service with one data key per application.
- **Q3: A**, the table above, with 1,827 days for approved and rejected applications.
- **Hosting:** the local stack only for now. No hosted environment is chosen.
- **Data:** a learning project with test data only, never real customer data.
- **Event data:** CRM, fraud and reporting get identifiers, status and reason codes only.
- **Audit roles:** the auditor role only searches. A separate compliance role handles legal holds,
  where one person requests and another confirms.
- **File size:** 6 MB for each application is the planning figure, checked by measurement.

Conditions: the user accepted the 5-year period knowing that its legal basis comes from secondary
sources. Compliance confirmation of the obligations above, and a hosting decision, are required
before any real customer data is stored. The local stack may use a software key service in place of an
HSM; the product is chosen when the `document` service is built.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 A: authenticated everywhere | Publisher identity is proven; tests match production | Credentials and access rules in the local stack | Audit evidence is attributable |
| Q1 B: hosted only | Simple local stack | Access errors are found late | Attributable only when hosted |
| Q1 C: none | No work | Forged events are possible | Unmet |
| Q2 A: envelope encryption | Erasure per applicant; independent of the store | Own encryption code and key records | Encrypted images, keys in KMS/HSM |
| Q2 B: server-side | Less code | Store sees plaintext; erasure per object copy | Encrypted images, keys in KMS/HSM |
| Q3 A: 5 years | Meets the reported obligation | More storage and longer exposure | Retention, if compliance confirms it |
| Q3 B: earlier image erasure | Less biometric data held | Risk of an incomplete record | Unknown until confirmed |
| Q3 C: 1 year | Least storage | Below the reported obligation | Unmet, if compliance confirms it |

## Anti-patterns

- Treating the obligations above as legal advice or as confirmed.
- Putting identity numbers, names, images or scores in events or audit entries because topics are
  authenticated.
- Erasing an object but leaving its data key, or keeping the key in a backup without an end date.
- Loading real customer data into an environment before the conditions above are met.

## Verification

- `python3 scripts/check-docs.py` checks this record and its index row.
- PRD-003 carries this decision, and DEC-010 and DEC-013 name the part it replaces. With the first
  publishing service, update `deploy/local/compose.yaml` and its policy for Q1.
- Try to publish to an audit topic as another service and check that the broker refuses it. Destroy
  one data key and check that the images cannot be read from the store or a restored backup. Run the
  retention job with a fixed clock on each side of every period.
