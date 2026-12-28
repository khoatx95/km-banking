#!/usr/bin/env python3
"""Deterministic verification for the architecture documents of the PRDs (DEC-018).

Discovers docs/architecture/SAD-*.md, and also verifies docs/architecture/TEMPLATE.md against
docs/prd/TEMPLATE.md in a separate batch.

Checks (config/sad/README.md):
  1. YAML frontmatter + JSON Schema (check-jsonschema, config/schemas/sad.schema.json)
  2. Structure, requirement coverage & lifecycle policies (Conftest, sad.rego)
  3. Approved document immutability, with the gate that protects approved PRDs: modifying or
     deleting a document that is `approved` in PRD_BASE_DIR or Git PRD_BASE_REF (default HEAD)
     fails, unless a hash-bound `sad-amendment` in config/sad/amendments.json is repeated in a
     decided record
  4. Markdown formatting, prose, spelling and links, with the PRD settings in config/prd
  5. Mermaid diagrams and Gherkin blocks (tools/prd/validate.mjs)

Usage:
    python3 scripts/check-sad.py [--root DIR] [--base-ref REF] [--online] [FILE...]

Exit codes: 0 valid, 1 verification findings, 2 missing tool or usage error.
"""
from collections import Counter
import importlib.util
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile

SPEC = importlib.util.spec_from_file_location("check_prd", Path(__file__).with_name("check-prd.py"))
prd = importlib.util.module_from_spec(SPEC)
sys.modules["check_prd"] = prd
SPEC.loader.exec_module(prd)

REPO = Path(__file__).resolve().parents[1]
FOLDER = "docs/architecture"
TEMPLATES = (f"{FOLDER}/TEMPLATE.md", "docs/prd/TEMPLATE.md")
TOOLS = ("prd-validate", "markdownlint-cli2", "cspell", "vale", "lychee", "conftest", "check-jsonschema")
DECISION_STATUS = re.compile(r"^- Status: (\w+)\s*$", re.M)


def is_sad(rel_posix):
    return re.fullmatch(rf"{FOLDER}/SAD-[^/]+\.md", rel_posix) is not None


def discover(root):
    return sorted(path.resolve() for path in (root / FOLDER).glob("SAD-*.md"))


SAD_KIND = prd.DocumentKind("SAD", is_sad, discover, "config/sad/amendments.json", "sad-amendment")


def decisions(root):
    """{DEC-NNN: status} of the decision records."""
    found = {}
    for path in sorted((root / "knowledge/decisions").glob("DEC-[0-9][0-9][0-9]-*.md")):
        status = DECISION_STATUS.search(prd.strip_fences(path.read_text(encoding="utf-8")))
        found[path.name[:7]] = status.group(1) if status else "unknown"
    return found


def prd_facts(files, root, tools):
    """{PRD-NNN: status, sensitivity and requirement IDs} of PRD `files`."""
    facts = {}
    if not files:
        return facts
    for file, entry in zip(files, prd.run_node_validator(tools, root, files).values()):
        frontmatter = entry["frontmatter"] or {}
        _, _, bodies = prd.split_sections(prd.strip_fences(prd.strip_frontmatter(file.read_text(encoding="utf-8"))))
        requirements = (prd.extract_items(bodies.get("Functional Requirements", ""), "FR")
                        + prd.extract_items(bodies.get("Non-Functional Requirements", ""), "NFR"))
        facts[frontmatter.get("id", file.name)] = {
            "status": frontmatter.get("status"),
            "security_impact": frontmatter.get("security_impact"),
            "data_classification": frontmatter.get("data_classification"),
            "requirements": [item["id"] for item in requirements],
        }
    return facts


def coverage(section):
    """(requirement ID, how it is met) for each ID in the first cell of the coverage table's rows."""
    rows = []
    for line in section.splitlines():
        if line.startswith("|"):
            cells = [cell.strip() for cell in line.strip().strip("|").split("|")]
            rows += [(requirement, " ".join(cells[1:]).strip()) for requirement in prd.REQ_REF.findall(cells[0])]
    return rows


def sad_fact(path, root, frontmatter, diagrams):
    body = prd.strip_fences(prd.strip_frontmatter(path.read_text(encoding="utf-8")))
    h1, sections, bodies = prd.split_sections(body)
    rows = coverage(bodies.get("Requirement Coverage", ""))
    counts = Counter(requirement for requirement, _ in rows)
    return {
        "path": prd.display_path(path, root),
        "filename": path.name,
        "h1": h1,
        "sections": sections,
        "frontmatter": frontmatter,
        "diagrams": diagrams,
        "coverage": sorted(counts),
        "duplicateCoverage": sorted(requirement for requirement, count in counts.items() if count > 1),
        "emptyCoverage": sorted(requirement for requirement, text in rows if not text),
        "placeholders": sorted(set(prd.PLACEHOLDER.findall(prd.INLINE_CODE.sub("", body)))),
        "unresolvedQuestions": prd.extract_unresolved_questions(bodies.get("Open Questions", "")),
    }


def check_batch(files, prds, root, tools, online):
    """Findings of architecture documents `files`, whose PRDs are in `prds`."""
    errors, facts, frontmatters = [], [], []
    for file, entry in zip(files, prd.run_node_validator(tools, root, files).values()):
        rel = prd.display_path(file, root)
        errors += [f"{rel}: {error}" for error in entry["errors"]]
        if entry["frontmatter"] is not None:
            frontmatters.append((rel, entry["frontmatter"]))
            facts.append(sad_fact(file, root, entry["frontmatter"], entry["mermaidCount"]))

    with tempfile.TemporaryDirectory(prefix="kbi-sad-") as tmpdir:
        names = {}
        for index, (rel, frontmatter) in enumerate(frontmatters):
            path = Path(tmpdir) / f"frontmatter-{index}.json"
            path.write_text(json.dumps(frontmatter), encoding="utf-8")
            names[str(path)] = rel
        if names:
            result = subprocess.run([tools["check-jsonschema"], "--schemafile", str(REPO / "config/schemas/sad.schema.json"),
                                     *names], capture_output=True, text=True)
            if result.returncode != 0:
                output = (result.stdout + result.stderr).strip()
                for path, rel in names.items():
                    output = output.replace(path, f"{rel} (frontmatter)")
                errors.append(f"Frontmatter schema violation:\n{output}")
            inventory = Path(tmpdir) / "sad-inventory.json"
            inventory.write_text(json.dumps({"sads": facts, "prds": prd_facts(prds, root, tools),
                                             "decisions": decisions(root)}), encoding="utf-8")
            result = subprocess.run([tools["conftest"], "test", str(inventory), "--policy",
                                     str(REPO / "config/conftest/policy"), "--namespace", "kbi.sad", "--no-color"],
                                    capture_output=True, text=True)
            if result.returncode != 0:
                output = result.stdout + result.stderr
                failures = re.findall(r"^FAIL - \S+ - kbi\.sad - (.*)$", output, re.M)
                errors += failures or [f"Conftest policy failed:\n{output.strip()}"]
    return errors + prd.text_errors(files, root, tools, online)


def main(argv):
    try:
        root, base_ref, base_dir, online, explicit = prd.parse_args(argv[1:], __doc__)
        tools = {name: prd.tool_path(name) for name in TOOLS}
        files = []
        for raw in explicit:
            candidate = next((path for path in (Path.cwd() / raw, root / raw) if path.is_file()), None)
            if candidate is None:
                raise ValueError(f"architecture document does not exist: {raw}")
            files.append(candidate.resolve())
        errors = [] if files else prd.immutability_errors(root, base_ref, base_dir, SAD_KIND)
        template, prd_template = (root / name for name in TEMPLATES)
        batches = [(files or discover(root), prd.discover_prds(root))]
        if not files and template.is_file():
            batches.append(([template.resolve()], [prd_template.resolve()] if prd_template.is_file() else []))
        checked = 0
        for documents, prds in batches:
            if documents:
                errors += check_batch(documents, prds, root, tools, online)
                checked += len(documents)
    except (OSError, ValueError, RuntimeError) as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 2
    if errors:
        print("\n".join(f"ERROR: {error}" for error in errors))
        return 1
    print(f"Architecture documents valid: {checked} file(s) passed schema, structure, requirement coverage, "
          "lifecycle, immutability, formatting, prose, spelling, link and diagram checks.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
