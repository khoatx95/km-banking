#!/usr/bin/env python3
"""One request to a service of the local stack, for health checks and repairs by hand.

    python3 scripts/service-request.py audit /actuator/health/readiness
    KBI_TOKEN=<token> python3 scripts/service-request.py audit /v1/dead-letter-replays --method POST

No core service publishes a port (PRD-004 AC-003), so a container joins the network `services` for
the one request and is removed afterwards. It checks the service's certificate against the local
authority. The token of the person who repairs is read from KBI_TOKEN and passed on standard input,
never on a command line.
"""
import argparse
import os
import subprocess
import sys

IMAGE = "curlimages/curl:8.24.0@sha256:7e4453d5b75226300a567e6b7b865d8c0da503d1550bbf5cd57849d69c8d9d4c"
SERVICES = ("application", "audit", "bff", "console", "document", "ekyc", "identity", "integration",
            "notification", "onboarding", "provisioning", "review", "risk", "screening")


def command(service, path, method, project):
    """The command that makes the request; it holds no secret."""
    return ["docker", "run", "--rm", "--interactive",
            "--network", f"{project}_services",
            # The volume of the test client holds the certificate of the local authority and no key.
            "--volume", f"{project}_test-client-certs:/certs:ro",
            "--read-only", "--cap-drop", "ALL", "--security-opt", "no-new-privileges:true",
            IMAGE,
            "--silent", "--show-error", "--max-time", "30", "--cacert", "/certs/ca.pem",
            "--header", "@-", "--request", method,
            "--write-out", "\nHTTP %{http_code}\n",
            f"https://{service}:8080{path}"]


def headers(token):
    """What the request reads from standard input."""
    return f"Authorization: Bearer {token}\n" if token else ""


def main(arguments=None, run=subprocess.run, environment=os.environ):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("service", choices=SERVICES)
    parser.add_argument("path", help="for example /actuator/health/readiness")
    parser.add_argument("--method", choices=("GET", "POST"), default="GET")
    parser.add_argument("--project", default="kbi-local", help="the Compose project of the stack")
    options = parser.parse_args(arguments)
    if not options.path.startswith("/"):
        parser.error("the path starts with /")
    token = environment.get("KBI_TOKEN", "")
    if any(character.isspace() for character in token):
        parser.error("KBI_TOKEN holds a token only, without spaces or line breaks")
    result = run(command(options.service, options.path, options.method, options.project),
                 input=headers(token), text=True, capture_output=True, check=False)
    sys.stdout.write(result.stdout)
    sys.stderr.write(result.stderr)
    if result.returncode:
        return result.returncode
    # curl answers 0 for any HTTP status; the caller of a repair needs to see a refusal.
    status = result.stdout.rsplit("HTTP ", 1)[-1].strip()
    return 0 if status.startswith("2") else 1


if __name__ == "__main__":
    sys.exit(main())
