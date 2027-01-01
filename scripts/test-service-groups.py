#!/usr/bin/env python3
"""Verify the parallel CI groups (scripts/service_groups.py, scripts/analysis_builds.py).

- Every service is in exactly one group, for any number of groups.
- The per-service checks cover their group only.
- Every matrix job that names a group numbers its matrix 1..N, so no group is left out.
- The analysis builds of all groups restore into one repository with their file times, which the
  freshness check reads; a service without a build, or a build that wrote no report, is an error.
"""
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time

import analysis_builds
import prebuilt_services
import service_groups

REPO = Path(__file__).resolve().parents[1]


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


def raises(call, text):
    try:
        call()
    except ValueError as error:
        expect(text in str(error), f"expected {text!r} in {error}")
        return
    raise AssertionError(f"expected an error with {text!r}")


# Partition: disjoint and complete, also with more groups than services.
services = [f"s{number:02}" for number in range(11)]
for count in (1, 2, 4, 6, 20):
    groups = [service_groups.select(reversed(services), f"{index}/{count}") for index in range(1, count + 1)]
    expect(sorted(name for group in groups for name in group) == services, f"{count} groups: {groups}")
    expect(max(map(len, groups)) - min(map(len, groups)) <= 1, f"{count} uneven groups: {groups}")
expect(service_groups.select(["b", "a"], None) == ["a", "b"], "without a group, every service")
for text in ("0/4", "5/4", "1", "1/0", "a/b", "-1/4", "1/4 "):
    raises(lambda: service_groups.parse(text), "A group is INDEX/COUNT")
expect(service_groups.take_option(["x", "--group", "2/3", "y"]) == (["x", "y"], "2/3"), "option removed")
expect(service_groups.take_option(["x"]) == (["x"], None), "no option")
raises(lambda: service_groups.take_option(["x", "--group"]), "needs INDEX/COUNT")

# The command line lists the repository's services that have the file.
listed = []
for index in (1, 2, 3):
    result = subprocess.run(["python3", str(REPO / "scripts/service_groups.py"), f"{index}/3", "Dockerfile"],
                            text=True, capture_output=True, check=True)
    listed += result.stdout.split()
expect(sorted(listed) == sorted(p.parent.name for p in (REPO / "services").glob("*/Dockerfile")), f"CLI: {listed}")
expect(subprocess.run(["python3", str(REPO / "scripts/service_groups.py"), "4/3", "Dockerfile"],
                      capture_output=True).returncode == 2, "an invalid group fails")

# A service without the file keeps its place, so the others stay in the same groups for every check.
with tempfile.TemporaryDirectory(prefix="kbi groups ") as temporary:
    root = Path(temporary)
    for name in ("alpha", "beta", "gamma", "delta"):
        (root / name).mkdir()
        (root / name / "pom.xml").touch()
        if name != "beta":
            (root / name / "integration-tests.json").touch()
    for index in (1, 2):
        built = service_groups.members(root, "integration-tests.json", f"{index}/2")
        checked = service_groups.members(root, "pom.xml", f"{index}/2")
        expect(set(built) <= set(checked) and {p.name for p in checked} - {p.name for p in built} <= {"beta"},
               f"group {index}: {built} {checked}")

# A check with a group covers that group's services only.
with tempfile.TemporaryDirectory(prefix="kbi groups ") as temporary:
    root = Path(temporary)
    for name in ("alpha", "beta", "gamma"):
        (root / name).mkdir()
        (root / name / "pom.xml").write_text(f"<project><artifactId>{name}</artifactId></project>")
    result = subprocess.run(["python3", str(REPO / "scripts/check-sbom.py"), "--group", "2/2", str(root)],
                            text=True, capture_output=True)
    expect("beta: no SBOM" in result.stdout and "alpha" not in result.stdout and "gamma" not in result.stdout,
           f"SBOM check of one group: {result.stdout}{result.stderr}")

# Workflows: the count is strategy.job-total, so the matrix must be numbered 1..N.
grouped = 0
for workflow in sorted((REPO / ".github/workflows").glob("*.yml")):
    text = workflow.read_text(encoding="utf-8")
    jobs = re.split(r"(?m)^  (?=[\w-]+:$)", text.split("\njobs:\n", 1)[1])
    for job in jobs:
        if "matrix.group" not in job:
            continue
        grouped += 1
        numbers = re.search(r"(?m)^        group: \[([\d, ]+)\]$", job)
        expect(numbers is not None, f"{workflow.name}: a group matrix is a list of numbers")
        values = [int(value) for value in numbers[1].split(",")]
        expect(values == list(range(1, len(values) + 1)), f"{workflow.name}: groups {values} are not 1..N")
        expect("GROUP: ${{ matrix.group }}/${{ strategy.job-total }}" in job, f"{workflow.name}: GROUP")
        expect("fail-fast: false" in job, f"{workflow.name}: one group's failure must not cancel the others")
expect(grouped >= 4, f"expected the grouped jobs, found {grouped}")


# Analysis builds: a fixture repository whose build commands write what Maven writes.
def service(repo, name, report=True):
    home = repo / "services" / name
    source = home / "src/main/java/com/kbi" / name / "App.java"
    source.parent.mkdir(parents=True)
    source.write_text("class App {}")
    write = ("mkdir -p target/classes target/dependency target/site/jacoco && echo c > target/classes/App.class"
             " && echo j > target/dependency/lib.jar" + (" && echo r > target/site/jacoco/jacoco.xml" if report else ""))
    (home / "architecture.json").write_text(json.dumps({
        "basePackage": f"com.kbi.{name}", "buildCommand": ["rm", "-rf", "target"],
        "classDirectories": ["target/classes"]}))
    (home / "sonar.json").write_text(json.dumps({
        "javaSource": "21", "libraries": ["target/dependency/*.jar"],
        "coverage": {"buildCommand": ["sh", "-c", write], "jacocoReports": ["target/site/jacoco/jacoco.xml"]}}))


def copy_declarations(source, target):
    for path in source.rglob("*"):
        if path.is_file() and "target" not in path.parts:
            (target / path.relative_to(source)).parent.mkdir(parents=True, exist_ok=True)
            (target / path.relative_to(source)).write_bytes(path.read_bytes())


with tempfile.TemporaryDirectory(prefix="kbi analysis ") as temporary:
    base = Path(temporary).resolve()
    builder, analyzer, artifacts = base / "builder", base / "analyzer", base / "artifacts"
    for name in ("alpha", "beta", "gamma"):
        service(builder, name)
    copy_declarations(builder, analyzer)  # the analyzing job's fresh checkout

    analysis_builds.build(builder, "1/2", artifacts)
    raises(lambda: analysis_builds.restore(analyzer, artifacts, base / "stamp.json"), "No build of beta")
    expect(not (analyzer / "services/alpha/target").exists(), "a missing build restores nothing")
    analysis_builds.build(builder, "2/2", artifacts)
    time.sleep(1.5)
    analysis_builds.restore(analyzer, artifacts, base / "stamp.json")

    os.environ[prebuilt_services.ENV] = str(base / "stamp.json")
    for name in ("alpha", "beta", "gamma"):
        home = analyzer / "services" / name
        since = prebuilt_services.started(home)
        expect(since is not None, f"{name} is in the stamp")
        written = [home / "target/classes/App.class", home / "target/site/jacoco/jacoco.xml",
                   home / "target/dependency/lib.jar"]
        prebuilt_services.require_fresh(written, since, name)
        original = builder / "services" / name / "target/classes/App.class"
        expect(abs(written[0].stat().st_mtime - original.stat().st_mtime) < 1, "the build's file time is kept")
    del os.environ[prebuilt_services.ENV]

    service(base / "unreported", "delta", report=False)
    raises(lambda: analysis_builds.build(base / "unreported", "1/1", base / "none"), "did not write")

print("Service group checks passed: partition, per-check grouping, matrix numbering, and the restored analysis "
      "builds with their file times.")
