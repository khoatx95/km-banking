#!/usr/bin/env python3
"""Verify scripts/check-sad.py: the real repository, an empty one and a compliant fixture pass, and each
kind of violation fails.

Every policy of sad.rego has its own Rego unit test (scripts/test-policies.py). The cases here prove that
the script extracts the facts of a document, runs each tool, and locks approved documents: a change,
deletion, rename or reopening fails against PRD_BASE_DIR and against a Git ref, while drafts may change,
a superseding document is accepted, and a hash-bound amendment passes only for its exact content.

The cases run in parallel, each in its own copy of the fixture.
"""
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[1]
SAD = "docs/architecture/SAD-001-orders.md"
DECISION = "knowledge/decisions/DEC-018-documents.md"
BASE_SAD = (REPO / "docs/architecture/TEMPLATE.md").read_text(encoding="utf-8") \
    .replace("SAD-000", "SAD-001").replace("PRD-000", "PRD-001").replace("Template Architecture", "Orders Architecture") \
    .replace("../../knowledge/architecture/01-code-architecture.md", "../../knowledge/decisions/README.md")
BASE_PRD = (REPO / "docs/prd/TEMPLATE.md").read_text(encoding="utf-8").replace("PRD-000", "PRD-001")
LOCKED = "approved SAD is immutable and cannot be modified"


def run(root, *arguments, **environment):
    env = {key: value for key, value in os.environ.items() if key not in ("PRD_BASE_REF", "PRD_BASE_DIR")}
    result = subprocess.run([sys.executable, str(REPO / "scripts/check-sad.py"), "--root", str(root), *arguments],
                            text=True, capture_output=True, env=env | environment)
    return result.returncode, result.stdout + result.stderr


def write(root, name, text):
    path = root / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def fixture(root, sad=BASE_SAD):
    write(root, "knowledge/decisions/README.md", "# Decisions\n")
    write(root, DECISION, "# DEC-018: Documents\n\n## What\n\n- Status: decided\n")
    write(root, "docs/prd/PRD-001-orders.md", BASE_PRD)
    write(root, SAD, sad)


def edit(old, new):
    def change(root):
        text = (root / SAD).read_text(encoding="utf-8")
        assert old in text, f"The fixture does not contain {old!r}"
        write(root, SAD, text.replace(old, new, 1))
    return change


CHANGE = edit("Indexed read and one write", "Indexed read and two writes")


def successor(root):
    write(root, "docs/architecture/SAD-002-orders.md", BASE_SAD.replace("SAD-001", "SAD-002").replace(
        "tags:", "supersedes:\n  - SAD-001\ntags:"))


def rename(root):
    (root / SAD).rename(root / "docs/architecture/SAD-001-renamed.md")


def amend(extra=""):
    def change(root):
        before = (root / SAD).read_bytes()
        CHANGE(root)
        entry = {"document": SAD, "baseSha256": hashlib.sha256(before).hexdigest(),
                 "sha256": hashlib.sha256((root / SAD).read_bytes()).hexdigest(), "decision": DECISION}
        write(root, "config/sad/amendments.json", json.dumps([entry]))
        write(root, DECISION, (root / DECISION).read_text() + f"\n```sad-amendment\n{json.dumps(entry)}\n```\n")
        with (root / SAD).open("a", encoding="utf-8") as file:
            file.write(extra)
    return change


DRAFT = BASE_SAD.replace("status: approved", "status: draft")
# (name, change, expected text or None when it must pass)
CONTENT = [
    ("compliant fixture", lambda root: None, None),
    ("missing frontmatter", edit("---\nid:", "id:"), "missing YAML frontmatter"),
    ("status outside the schema", edit("status: approved", "status: deprecated"), "Frontmatter schema violation"),
    ("removed section", edit("## Contracts", "### Contracts"), "second-level sections must be"),
    ("requirement without coverage", edit("| NFR-002 | SLO of the service |\n", ""), "NFR-002 of PRD-001 is missing"),
    ("coverage without explanation", edit("| SLO of the service |", "| |"), "does not say how NFR-002 is met"),
    ("requirement listed twice", edit("| NFR-002 |", "| NFR-001, NFR-002 |"), "lists NFR-001 more than once"),
    ("open question", edit("None.\n", "- Which broker?\n"), "forbids unresolved Open Questions"),
    ("placeholder", edit("Show the main path", "TBD, show the main path"), "forbids unresolved placeholders"),
    ("pending decision", lambda root: write(root, DECISION, "# DEC-018: Documents\n\n- Status: pending\n"),
     "requires related decision DEC-018 to be decided"),
    ("PRD in review", lambda root: write(root, "docs/prd/PRD-001-orders.md", BASE_PRD.replace(
        "status: approved", "status: in-review")), "requires an approved PRD-001"),
    ("no diagram", edit("```mermaid", "```text"), "at least one Mermaid diagram"),
    ("broken diagram", edit('Client["Client"] --> Orders', "Client --> --> [[["), "mermaid block #1"),
    ("formatting", edit("## Overview\n", "## Overview\n\n#### Skipped level\n"), "markdownlint-cli2 violations"),
    ("vague prose", edit("Show the main path", "Show the fast path"), "PRD.Ambiguity"),
    ("vague prose after two fences", edit("Show the main path", "```text\nsample\n```\n\nShow the fast path"), "PRD.Ambiguity"),
    ("spelling", edit("Show the main path", "Show the main paht"), "cspell spelling violations"),
    ("broken link", edit("decisions/README.md", "decisions/MISSING.md"), "Lychee link violations"),
]
# The same with the state of the base: (name, base document, change, expected text)
HISTORY = [
    ("unchanged approved document", BASE_SAD, lambda root: None, None),
    ("changed approved document", BASE_SAD, CHANGE, LOCKED),
    ("reopened approved document", BASE_SAD, edit("status: approved", "status: draft"), LOCKED),
    ("status with a comment is still approved", BASE_SAD.replace("status: approved", "status: approved # final"),
     CHANGE, LOCKED),
    ("deleted approved document", BASE_SAD, lambda root: (root / SAD).unlink(), "cannot be deleted or renamed"),
    ("renamed approved document", BASE_SAD, rename, "cannot be deleted or renamed"),
    ("changed draft", DRAFT, CHANGE, None),
    ("approval of a draft", DRAFT, edit("status: draft", "status: approved"), None),
    ("superseding document", BASE_SAD, successor, None),
    ("bound amendment", BASE_SAD, amend(), None),
    ("amendment with another byte", BASE_SAD, amend("\n<!-- more -->\n"), LOCKED),
]


def verdict(name, expected, code, output):
    if (code != 0) if expected is None else (code != 1 or expected not in output):
        return f"{name}: expected {'a pass' if expected is None else repr(expected)}, got exit {code}:\n{output}"
    return None


def content_case(case):
    name, change, expected = case
    with tempfile.TemporaryDirectory(prefix="kbi-sad-test-") as folder:
        root = Path(folder)
        fixture(root)
        change(root)
        return verdict(name, expected, *run(root))


def history_case(case):
    name, base, change, expected = case
    with tempfile.TemporaryDirectory(prefix="kbi-sad-test-") as folder:
        root, former = Path(folder) / "repo", Path(folder) / "base"
        fixture(root, base)
        shutil.copytree(root, former)
        change(root)
        return verdict(name, expected, *run(root, PRD_BASE_DIR=str(former)))


def git_case(_):
    """The Git comparison: uncommitted against HEAD, and committed against an earlier ref."""
    with tempfile.TemporaryDirectory(prefix="kbi-sad-test-") as folder:
        root = Path(folder)
        fixture(root)
        env = {key: value for key, value in os.environ.items() if not key.startswith("GIT_")}

        def commit(message):
            for command in (["add", "-A"], ["-c", "user.name=test", "-c", "user.email=test@example.com", "-c",
                                            "commit.gpgsign=false", "commit", "-q", "--no-verify", "-m", message]):
                subprocess.run(["git", "-C", str(root), *command], check=True, env=env)

        subprocess.run(["git", "init", "-q", str(root)], check=True, env=env)
        commit("approve")
        failures = [verdict("unchanged against HEAD", None, *run(root))]
        CHANGE(root)
        failures.append(verdict("changed against HEAD", LOCKED, *run(root)))
        commit("change")
        failures.append(verdict("changed against an earlier ref", LOCKED, *run(root, PRD_BASE_REF="HEAD~1")))
        return "\n".join(filter(None, failures)) or None


def repository_case(_):
    with tempfile.TemporaryDirectory(prefix="kbi-sad-test-") as folder:
        return (verdict("the real repository", None, *run(REPO))
                or verdict("a repository without documents", None, *run(Path(folder))))


jobs = [(repository_case, None), (git_case, None), *((content_case, case) for case in CONTENT),
        *((history_case, case) for case in HISTORY)]
with ThreadPoolExecutor(max_workers=max(2, os.cpu_count() or 2)) as pool:
    failed = [result for result in pool.map(lambda job: job[0](job[1]), jobs) if result]
if failed:
    raise AssertionError("\n\n".join(failed))
print(f"Architecture document self-tests passed: the repository, an empty one, the Git comparison, {len(CONTENT)} content "
      f"cases and {len(HISTORY)} cases of the lock on approved documents.")
