#!/usr/bin/env python3
"""One onboarding journey through the gateway of a throwaway stack of every service (PRD-004 AC-001).

The stack is the local deployment (deploy/local/compose.yaml) with fresh secrets, a fresh local
authority and empty databases, as scripts/test-deployed.py starts it for one service. The test client
(tools/test-client) then plays the app and its phone, from the phone number to COMPLETED. New
applications are accepted in this stack only; --terms also turns terms acceptance on. With --recovery
the customer then replaces the phone, and an attacker tries to (PRD-005). The stack and its volumes
are removed afterwards.

Usage: test-journey.py [--image service=ref ...] [--terms] [--recovery] [--keep]
An --image uses an image that is built already instead of building that service.
"""

import argparse
import importlib.util
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
spec = importlib.util.spec_from_file_location("deployed", REPO / "scripts/test-deployed.py")
deployed = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deployed)
deliver, platform_local, resource_guard = deployed.deliver, deployed.platform_local, deployed.resource_guard

PROJECT = "kbi-journey"


def build(tag, service):
    subprocess.run(["docker", "build", "--quiet", "-t", tag, "-f", f"services/{service}/Dockerfile", "."],
                   cwd=REPO, check=True)


def environment(sh, images, temporary, terms):
    """The environment of a throwaway stack in which every service runs, so no neighbour has a stand-in."""
    env, ca, identities = deployed.stack_environment(sh, images, temporary)
    # The settings of a single service's test stack replace its neighbours with stand-ins; here every
    # neighbour runs.
    for name in images:
        for variable in deployed.settings(name).get("env", {}):
            env.pop(variable, None)
    env["ONBOARDING_NEW_APPLICATIONS"] = "true"
    env["ONBOARDING_TERMS_ACCEPTANCE"] = "true" if terms else "false"
    return env, ca, identities


def deployable():
    """The services that have an image to build."""
    return [name for name in deliver.SERVICES if (REPO / "services" / name / "Dockerfile").is_file()]


def journey(sh, images, terms, keep, recovery=False):
    """Returns 0 when the journey ends in an open account, 1 when it does not and 2 when it cannot run."""
    env = None
    with tempfile.TemporaryDirectory(prefix="kbi-journey-") as temporary:
        try:
            env, _, identities = environment(sh, images, temporary, terms)
            deployed.start_stack(sh, env, images, PROJECT, identities)
            # The services send their traces there, as in the local stack.
            deliver.compose(sh, env, "up", "-d", "--wait", "jaeger", project=PROJECT)
            print(f"journey: stack {PROJECT} is up; the test client starts", flush=True)
            command = ["docker", "compose", "-f", str(deliver.COMPOSE), "--profile", "simulators", "-p", PROJECT,
                       "run", "--rm", "--no-deps", "-T"]
            command += (["--entrypoint", "node", "test-client", "/app/recovery.mjs"] if recovery
                        else ["test-client"])
            result = sh.run(command, env=env, check=False)
            print(result.stdout, end="")
            if result.returncode != 0:
                print(result.stderr[-2000:])
                logs = deliver.compose(sh, env, "logs", "--no-color", project=PROJECT).stdout.splitlines()
                print(deliver.compose(sh, env, "ps", "--format", "{{.Service}}: {{.Status}}", project=PROJECT).stdout)
                print("journey: the last warnings and errors of the stack:")
                print("\n".join([line[:600] for line in logs if '"ERROR"' in line or '"WARN"' in line][-40:]))
            return 0 if result.returncode == 0 else 1
        except (deliver.DeliveryError, platform_local.PlatformError, subprocess.CalledProcessError) as error:
            print(f"journey: could not run: {error}")
            return 2
        finally:
            if env and not keep:
                deliver.compose(sh, env, "down", "-v", project=PROJECT)


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--image", action="append", default=[], metavar="SERVICE=REF")
    parser.add_argument("--terms", action="store_true", help="also turn terms acceptance on")
    parser.add_argument("--recovery", action="store_true",
                        help="the customer then replaces the phone, and an attacker tries to (PRD-005)")
    parser.add_argument("--keep", action="store_true", help="leave the stack running")
    args = parser.parse_args(argv)
    given = dict(entry.split("=", 1) for entry in args.image)
    services = deployable()
    if unknown := [name for name in given if name not in services]:
        parser.error(f"unknown service {', '.join(unknown)}")
    if problem := resource_guard.problem(REPO):
        print(f"journey: could not run: {problem}")
        return 2
    images = {}
    for name in services:
        images[name] = given.get(name, f"kbi-check/{name}:latest")
        if name not in given:
            build(images[name], name)
    return journey(deliver.Shell(), images, args.terms, args.keep, args.recovery)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
