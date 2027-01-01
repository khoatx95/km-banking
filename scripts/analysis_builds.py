#!/usr/bin/env python3
"""Build the SonarQube analysis inputs in parallel CI jobs, and hand them to the job that analyzes.

`build` runs, for each Java service of one group (scripts/service_groups.py), the architecture
build and then the coverage build, and packs what the analysis reads (compiled classes, dependency
libraries, JaCoCo reports) into DIRECTORY/group-INDEX.tar, with the build's start time and services
in group-INDEX.json.

`restore` unpacks every group of DIRECTORY into the repository and writes the stamp that
KBI_PREBUILT_SERVICES names (scripts/prebuilt_services.py), so scripts/check-quality.py does not
build the services again and still rejects a class or report older than the builds. It fails when a
Java service has no build.

Usage:
    python3 scripts/analysis_builds.py build --group INDEX/COUNT DIRECTORY
    python3 scripts/analysis_builds.py restore DIRECTORY STAMP
"""
import json
from pathlib import Path
import subprocess
import sys
import tarfile
import time

import service_groups
from sonar_reports import module_from

REPO = Path(__file__).resolve().parents[1]
ARCHITECTURE = module_from(REPO / "scripts/check-architecture.py")
QUALITY = module_from(REPO / "scripts/check-quality.py")


def java_services(repo):
    sources = list(ARCHITECTURE.production_sources(repo / "services"))
    return sorted({repo / "services" / source.relative_to(repo / "services").parts[0] for source in sources})


def outputs(repo, service):
    """The files and directories of a built service that the analysis reads."""
    config = QUALITY.sonar_config(service)
    _, _, classes = ARCHITECTURE.configuration(service)
    paths = [path for path in classes if path.is_dir()]
    for pattern in config["libraries"]:
        paths += sorted(service.glob(pattern))
    paths += [service / report for report in config["coverage"]["jacocoReports"]]
    missing = [str(path) for path in paths if not path.exists()]
    if missing:
        raise ValueError(f"{service.name}: the build did not write {', '.join(missing)}")
    return [path.resolve().relative_to(repo.resolve()) for path in paths]


def build(repo, group, directory):
    index, _ = service_groups.parse(group)
    services = service_groups.select(java_services(repo), group)
    started = time.time()
    packed = []
    for service in services:
        _, command, _ = ARCHITECTURE.configuration(service)
        for step in (command, QUALITY.sonar_config(service)["coverage"]["buildCommand"]):
            print(f"Building {service.name}: {' '.join(step)}", flush=True)
            subprocess.run(step, cwd=service, check=True)
        packed += outputs(repo, service)
    directory.mkdir(parents=True, exist_ok=True)
    with tarfile.open(directory / f"group-{index}.tar", "w") as archive:
        for path in packed:
            archive.add(repo / path, arcname=path.as_posix())
    (directory / f"group-{index}.json").write_text(json.dumps(
        {"started": started, "services": [service.name for service in services]}) + "\n", encoding="utf-8")
    print(f"Group {group}: {', '.join(service.name for service in services) or 'no services'}")


def restore(repo, directory, stamp):
    manifests = [json.loads(path.read_text(encoding="utf-8")) for path in sorted(directory.glob("group-*.json"))]
    built = {name for manifest in manifests for name in manifest["services"]}
    missing = [service.name for service in java_services(repo) if service.name not in built]
    if missing:
        raise ValueError(f"No build of {', '.join(missing)} in {directory}")
    for archive_path in sorted(directory.glob("group-*.tar")):
        with tarfile.open(archive_path) as archive:
            archive.extractall(repo, filter="data")  # Keeps each file's time, which the freshness check reads.
    stamp.parent.mkdir(parents=True, exist_ok=True)
    stamp.write_text(json.dumps({
        "started": min((manifest["started"] for manifest in manifests), default=time.time()),
        "services": [str(repo / "services" / name) for name in sorted(built)]}) + "\n", encoding="utf-8")
    print(f"Restored the builds of {len(built)} service(s)")


def main(argv):
    try:
        args, group = service_groups.take_option(argv[1:])
        if len(args) == 2 and args[0] == "build" and group:
            build(REPO, group, Path(args[1]).resolve())
        elif len(args) == 3 and args[0] == "restore" and not group:
            restore(REPO, Path(args[1]).resolve(), Path(args[2]).resolve())
        else:
            print(__doc__, file=sys.stderr)
            return 2
    except (ValueError, OSError, KeyError, subprocess.CalledProcessError, tarfile.TarError) as error:
        print(f"Analysis builds failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
