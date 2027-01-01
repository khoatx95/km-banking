# Architecture document verification

`python3 scripts/check-sad.py` checks the [architecture documents](../../docs/architecture/README.md) of the
PRDs (`docs/architecture/SAD-*.md`) and their template
([DEC-018](../../knowledge/decisions/DEC-018-architecture-documents-for-prds.md)). It runs in the
`Standards verification` CI workflow, and by hand through `scripts/verify-local.py`.

1. **Frontmatter** against [sad.schema.json](../schemas/sad.schema.json).
2. **Policies** in [sad.rego](../conftest/policy/sad.rego) (namespace `kbi.sad`):
   - unique ID, file name and H1 that match it, the twelve sections in order, at least one Mermaid diagram;
   - one current document per PRD; a newer one names the older in `supersedes`;
   - the coverage table names every `FR` and `NFR` of the PRD once, with an explanation, and no other;
   - `security_impact` and `data_classification` equal those of the PRD; related decisions exist;
   - `in-review` and `approved` need an approved PRD, reviewers, a security reviewer for sensitive data, and no
     placeholders;
   - `approved` also needs `approvers`, `approved_at`, no open questions, and only decided related decisions.
3. **Immutability.** The gate of `scripts/check-prd.py` compares approved documents with `PRD_BASE_DIR` or the Git
   ref `PRD_BASE_REF` (default `HEAD`). A change, rename or deletion fails. The exception is an exact SHA-256
   transition in [amendments.json](amendments.json) (`document`, `baseSha256`, `sha256`, `decision`), repeated in a
   `sad-amendment` block of a decided record.
4. **Text**, with the settings in [config/prd](../prd/README.md): markdownlint-cli2, Vale, cspell and Lychee.
5. **Diagrams**: every Mermaid block is parsed.

```sh
python3 scripts/check-sad.py                     # all documents, immutability and the template
python3 scripts/check-sad.py docs/architecture/SAD-001-onboarding-core.md   # one file, without immutability
python3 scripts/check-sad.py --base-ref main     # compare approved documents with a Git ref
python3 scripts/test-sad.py                      # self-test of the checks
```
