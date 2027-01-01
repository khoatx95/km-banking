#!/usr/bin/env python3
"""Split the services into groups, so CI runs the slow per-service checks in parallel jobs.

A group is written INDEX/COUNT, for example 2/4. The service directories, sorted by name, are
dealt out in turn, so each service is in exactly one of the COUNT groups, every check puts it in the
same group whichever files it has, and a new service needs no registration. Without a group, a check
covers every service.

Usage: python3 scripts/service_groups.py INDEX/COUNT FILE
prints, one per line, the group's services under services/ that have FILE.
"""
from pathlib import Path
import re
import sys

REPO = Path(__file__).resolve().parents[1]


def parse(text):
    """(index, count) of "INDEX/COUNT"; ValueError otherwise."""
    match = re.fullmatch(r"([1-9][0-9]*)/([1-9][0-9]*)", text)
    if not match or int(match[1]) > int(match[2]):
        raise ValueError(f"A group is INDEX/COUNT with 1 <= INDEX <= COUNT, not {text!r}")
    return int(match[1]), int(match[2])


def select(services, group):
    """The members of `services` in `group`, or all of them when the group is None."""
    ordered = sorted(services)
    if group is None:
        return ordered
    index, count = parse(group)
    return ordered[index - 1::count]


def members(root, file, group):
    """The service directories under `root` in `group` that have `file`."""
    directories = (path for path in Path(root).iterdir() if path.is_dir())
    return [directory for directory in select(directories, group) if (directory / file).is_file()]


def take_option(argv):
    """Remove `--group INDEX/COUNT` from argv; returns (the other arguments, the group or None)."""
    if "--group" not in argv:
        return argv, None
    at = argv.index("--group")
    if at + 1 >= len(argv):
        raise ValueError("--group needs INDEX/COUNT")
    parse(argv[at + 1])
    return argv[:at] + argv[at + 2:], argv[at + 1]


def main(argv):
    if len(argv) != 3:
        print(__doc__, file=sys.stderr)
        return 2
    try:
        for service in members(REPO / "services", argv[2], argv[1]):
            print(service.name)
    except ValueError as error:
        print(error, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
