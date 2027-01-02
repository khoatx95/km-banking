#!/usr/bin/env python3
"""The load test of PRD-004 AC-016 in a throwaway stack of every service (SAD-004).

The stack is the one of scripts/test-journey.py. The load generator (tools/test-client/load.mjs) runs
in the test client's container, on the network `edge`, with addresses of its own, so that the limits
per address hold and are not raised. It opens --journeys accounts in --minutes while further phones
ask for their status, rising over the first minute to --rate times a second (DEC-040). Then 1,000 waiting cases are put into the review queue,
and staff sign in and load the console's pages. --recoveries of the customers replace their phone
while the applications arrive (PRD-005 AC-022).

It judges NFR-001 (a step request within 500 ms at p95 at 50 requests a second; gateway and bff add at
most 50 ms of it), NFR-002 (at most 0.5% of requests end in a server error), NFR-003 (the case queue
within 2 s at p95 with 1,000 waiting cases) and NFR-007 (audit search and the waiting lists within
2 s at p95). Of PRD-005 it judges NFR-001 (a step request of a recovery within 500 ms at p95),
NFR-003 (at least 90% of the checks end within 60 s) and NFR-008 (at most 0.5% server errors). The measured numbers go to build/reports/load/load.json. They hold for the machine that
ran it.

Usage: test-load.py [--image service=ref ...] [--journeys N] [--minutes N] [--rate N]
                    [--recoveries N] [--keep]
An --image uses an image that is built already instead of building that service.
Exit codes: 0 every target met, 1 a target missed, 2 the test could not run.
"""

import argparse
import hashlib
import hmac
import http.cookiejar
import importlib.util
import ipaddress
import json
import re
import ssl
import struct
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
spec = importlib.util.spec_from_file_location("journey", REPO / "scripts/test-journey.py")
journey = importlib.util.module_from_spec(spec)
spec.loader.exec_module(journey)
deployed, deliver, platform_local = journey.deployed, journey.deliver, journey.platform_local
resource_guard = journey.resource_guard

PROJECT = "kbi-load"
GENERATOR = "kbi-load-generator"
REPORTS = REPO / "build/reports/load"
ADDRESSES = 150
WAITING_CASES = 1000
SAMPLES = 60
# The staff browser is one address to the gateway, which gives it 100 requests a minute.
PACE = 0.75
TARGETS = {"stepP95": 500, "addedP95": 50, "serverErrors": 0.005, "pageP95": 2000, "checkedInTime": 0.9}


def percentile(values, share):
    """The value below which the share of the values lies, by the nearest rank; None without values."""
    ordered = sorted(values)
    return ordered[max(0, -(-int(share * 1000) * len(ordered) // 1000) - 1)] if ordered else None


def totp(secret, at):
    """The time-based code of RFC 6238: six digits for a period of 30 seconds."""
    digest = hmac.new(secret.encode(), struct.pack(">Q", int(at) // 30), hashlib.sha1).digest()
    offset = digest[-1] & 15
    return f"{(int.from_bytes(digest[offset:offset + 4], 'big') & 0x7FFFFFFF) % 1_000_000:06d}"


def judge(load, rate, added, pages, restarted=()):
    """Each target with what was measured: (what, measured, target, met). A measure that is missing is
    a target that is not met."""
    steps = load["stepsAtRate"]["p95"]
    achieved = load["requests"]["sent"] / load["requests"]["seconds"] if load["requests"]["seconds"] else 0
    errors = load["serverErrors"] / load["total"] if load["total"] else None
    added_p95 = percentile(added, 0.95)
    results = [
        ("status requests a second", round(achieved, 1), rate, achieved >= 0.98 * rate),
        ("step request p95 at that rate (ms)", steps, TARGETS["stepP95"],
         steps is not None and steps <= TARGETS["stepP95"]),
        (f"added by gateway and bff p95 (ms, {len(added)} traces)", added_p95, TARGETS["addedP95"],
         added_p95 is not None and added_p95 <= TARGETS["addedP95"]),
        ("share of server errors", None if errors is None else round(errors, 4), TARGETS["serverErrors"],
         errors is not None and errors <= TARGETS["serverErrors"]),
        ("accounts opened", load["opened"], load["journeys"], load["opened"] == load["journeys"]),
        ("containers restarted" + (f": {', '.join(restarted)}" if restarted else ""), len(restarted), 0,
         not restarted),
    ]
    if load.get("recoveries", {}).get("asked"):
        results += judge_recoveries(load)
    for name, (times, refused) in pages.items():
        p95 = percentile(times, 0.95)
        results.append((f"{name} p95 (ms)" + (f", {refused} refused" if refused else ""),
                        None if p95 is None else round(p95), TARGETS["pageP95"],
                        p95 is not None and not refused and p95 <= TARGETS["pageP95"]))
    return results


def judge_recoveries(load):
    """The targets of PRD-005 NFR-001, NFR-003 and NFR-008 (AC-022)."""
    recoveries = load["recoveries"]
    ended = recoveries["completed"] + recoveries["waiting"]
    steps = load["recoverySteps"]["p95"]
    in_time = recoveries["within60"] / recoveries["checked"] if recoveries["checked"] else None
    errors = load["recoveryServerErrors"] / load["recoveryRequests"] if load["recoveryRequests"] else None
    return [
        ("recoveries that ended as required", ended, recoveries["asked"], ended == recoveries["asked"]),
        ("recovery step request p95 (ms)", steps, TARGETS["stepP95"],
         steps is not None and steps <= TARGETS["stepP95"]),
        ("share of recovery checks within 60 s", None if in_time is None else round(in_time, 3),
         TARGETS["checkedInTime"], in_time is not None and in_time >= TARGETS["checkedInTime"]),
        ("share of server errors of recovery", None if errors is None else round(errors, 4),
         TARGETS["serverErrors"], errors is not None and errors <= TARGETS["serverErrors"]),
    ]


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *arguments):
        return None


class Browser:
    """What a staff browser does: it keeps cookies and follows the redirects it is told to follow."""

    def __init__(self, ca):
        self.opener = urllib.request.build_opener(
            urllib.request.ProxyHandler({}), NoRedirect(),
            urllib.request.HTTPSHandler(context=ssl.create_default_context(cafile=ca)),
            urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

    def send(self, url, data=None, content_type="application/x-www-form-urlencoded"):
        """Returns the status, the Location as a whole address and the body."""
        headers = {"Accept": "text/html"}
        if data is not None:
            headers["Content-Type"] = content_type
        try:
            with self.opener.open(urllib.request.Request(url, data=data, headers=headers), timeout=90) as answer:
                return answer.status, None, answer.read().decode()
        except urllib.error.HTTPError as answer:
            location = answer.headers.get("Location")
            return answer.code, location and urllib.parse.urljoin(url, location), answer.read().decode()

    def submit(self, url, fields):
        return self.send(url, urllib.parse.urlencode(fields).encode())

    def upload(self, url, fields, content):
        boundary = f"boundary-{uuid.uuid4().hex}"
        parts = [f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n{value}\r\n'
                 for name, value in fields.items()]
        parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="list.txt"\r\n'
                     f"Content-Type: text/plain\r\n\r\n{content}\r\n--{boundary}--\r\n")
        return self.send(url, "".join(parts).encode(), f"multipart/form-data; boundary={boundary}")


def found(pattern, page):
    match = re.search(pattern, page)
    if not match:
        raise RuntimeError(f"the page has no {pattern}: {page[:300]}")
    return match.group(1)


def sign_in(base, ca, name, factors):
    """A browser with the session of the person, after the password and the second factor."""
    browser = Browser(ca)
    status, location, page = browser.send(f"{base}/console/sign-in")
    for _ in range(8):
        if status in (302, 303):
            if location.startswith(f"{base}/console/callback"):
                status, _, page = browser.send(location)
                if status != 303:
                    raise RuntimeError(f"{name}: the sign-in was refused with {status}")
                return browser
            status, location, page = browser.send(location)
            continue
        action = found(r'<form[^>]*action="([^"]+)"', page).replace("&amp;", "&")
        fields = ({"username": name, "password": factors["PASSWORD"]} if 'name="password"' in page
                  else {"otp": totp(factors["TOTP"], time.time())})
        status, location, page = browser.submit(action, fields)
    raise RuntimeError(f"{name}: the sign-in did not end")


def page_times(browser, url, samples=SAMPLES, sleep=time.sleep):
    """How long the page took, `samples` times, and how often it was refused."""
    times, refused = [], 0
    for _ in range(samples):
        sleep(PACE)
        before = time.monotonic()
        status, _, _ = browser.send(url)
        if status == 200:
            times.append((time.monotonic() - before) * 1000)
        else:
            refused += 1
    return times, refused


def seed_cases(sh, env, count):
    """Waiting cases of synthetic applications, straight into the queue of review."""
    deliver.psql(sh, env, deliver.SERVICES["review"]["database"], project=PROJECT, sql=f"""
insert into review_case (case_id, application_id, command_id, priority, risk_reasons, status, opened_at, due_at)
select gen_random_uuid(), gen_random_uuid(), gen_random_uuid(),
       case when number % 10 = 0 then 'HIGH' else 'NORMAL' end, 'input-screening-missing', 'OPEN',
       now() - make_interval(secs => number), now() + interval '4 hours' - make_interval(secs => number)
from generate_series(1, {count}) as number;
""")


def fill_waiting_lists(base, first, second, applications):
    """A list in force and one that waits, both of 50,000 numbers, and hold requests that wait."""
    def proposed(prefix):
        _, _, page = first.send(f"{base}/console/blocklist")
        numbers = "\n".join(f"{prefix}{number:06d}" for number in range(50_000))
        status, _, body = first.upload(f"{base}/console/blocklist", {
            "_csrf": found(r'name="_csrf" value="([^"]+)"', page),
            "importId": found(r'name="importId" value="([^"]+)"', page)}, numbers)
        if status != 303:
            raise RuntimeError(f"a blocklist of 50,000 numbers was refused with {status}: {body[:300]}")
        return numbers

    numbers = proposed("079100")
    _, _, page = second.send(f"{base}/console/blocklist")
    action = found(r'action="(/console/blocklist/[0-9a-f-]{36}/approval)"', page)
    status, _, body = second.upload(base + action, {"_csrf": found(r'name="_csrf" value="([^"]+)"', page)}, numbers)
    if status != 303:
        raise RuntimeError(f"the approval was refused with {status}: {body[:300]}")
    proposed("079200")
    for application in applications:
        time.sleep(2 * PACE)
        _, _, page = first.send(f"{base}/console/holds")
        status, _, body = first.submit(f"{base}/console/holds", {
            "_csrf": found(r'name="_csrf" value="([^"]+)"', page), "applicationId": application,
            "change": "PLACE", "reasonCode": "COURT_ORDER", "caseReference": "CASE-LOAD-1"})
        if status != 303:
            raise RuntimeError(f"a hold request was refused with {status}: {body[:300]}")


def server_times(answer):
    """The server spans of each trace in an answer of Jaeger's query API (v3, OTLP in JSON, one document
    or several in a row): trace ID to service name to durations in milliseconds."""
    traces, position, decoder, text = {}, 0, json.JSONDecoder(), answer.strip()
    while position < len(text):
        document, position = decoder.raw_decode(text, position)
        for resource in document["result"].get("resourceSpans", []):
            service = next(attribute["value"]["stringValue"] for attribute in resource["resource"]["attributes"]
                           if attribute["key"] == "service.name")
            for scope in resource["scopeSpans"]:
                for span in scope["spans"]:
                    if span.get("kind") in (2, "SPAN_KIND_SERVER"):
                        took = (int(span["endTimeUnixNano"]) - int(span["startTimeUnixNano"])) / 1_000_000
                        traces.setdefault(span["traceId"], {}).setdefault(service, []).append(took)
        while position < len(text) and text[position].isspace():
            position += 1
    return traces


def added_time(servers):
    """What gateway and bff added to one request of onboarding, in milliseconds, or None: the time of
    the request at the gateway less the time of it at onboarding."""
    if set(servers) != {"gateway", "bff", "onboarding"} or any(len(spans) != 1 for spans in servers.values()):
        return None
    return servers["gateway"][0] - servers["onboarding"][0]


def sample_traces(url, added, stop):
    """Collects the added time of recent requests while the load runs; Jaeger keeps only the latest."""
    seen = set()
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    while not stop.wait(20):
        now = time.time()
        query = urllib.parse.urlencode({
            "query.service_name": "gateway", "query.search_depth": 200,
            "query.start_time_min": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(now - 40)),
            "query.start_time_max": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(now))})
        try:
            with opener.open(f"{url}/api/v3/traces?{query}", timeout=30) as answer:
                traces = server_times(answer.read().decode())
        except (OSError, ValueError, KeyError, StopIteration) as error:
            print(f"load: no traces this time: {error}", flush=True)
            continue
        for identifier, servers in traces.items():
            if identifier not in seen and (value := added_time(servers)) is not None:
                seen.add(identifier)
                added.append(value)


def restarts(sh):
    """How often Docker has restarted each container of the stack, for example after it passed its
    memory limit."""
    containers = sh.run(["docker", "ps", "-aq", "--filter", f"label=com.docker.compose.project={PROJECT}"]).stdout.split()
    counted = sh.run(["docker", "inspect", "--format",
                      '{{index .Config.Labels "com.docker.compose.service"}} {{.RestartCount}}', *containers]).stdout
    return {name: int(count) for name, count in (line.split() for line in counted.splitlines())}


def restarted_since(before, after):
    return sorted(name for name, count in after.items() if count > before.get(name, 0))


def client_addresses(subnet, count):
    """Addresses at the end of the subnet, where Docker assigns none."""
    network = ipaddress.ip_network(subnet)
    return [str(network.broadcast_address - 1 - number) for number in range(count)]


def start_generator(sh, env):
    """The test client's container, waiting, with 150 addresses on the network edge."""
    sh.run(["docker", "rm", "-f", GENERATOR], check=False)
    sh.run(["docker", "compose", "-f", str(deliver.COMPOSE), "--profile", "simulators", "-p", PROJECT, "run", "-d",
            "--no-deps", "--name", GENERATOR, "--entrypoint", "sleep", "test-client", "infinity"], env=env)
    sh.run(["docker", "update", "--memory", "1g", "--memory-swap", "1g", "--cpus", "2", GENERATOR])
    subnet = sh.run(["docker", "network", "inspect", f"{PROJECT}_edge",
                     "--format", "{{(index .IPAM.Config 0).Subnet}}"]).stdout.strip()
    interfaces = sh.run(["docker", "exec", GENERATOR, "ip", "-o", "-4", "addr", "show"]).stdout
    edge = next(line.split()[1] for line in interfaces.splitlines()
                if ipaddress.ip_interface(line.split()[3]).ip in ipaddress.ip_network(subnet))
    addresses = client_addresses(subnet, ADDRESSES)
    prefix = ipaddress.ip_network(subnet).prefixlen
    add = " && ".join(f"ip addr add {address}/{prefix} dev {edge}" for address in addresses)
    # Only this throwaway container gets further addresses; the gateway and its limits stay as they are.
    sh.run(["docker", "exec", "--privileged", "--user", "0", GENERATOR, "sh", "-c", add])
    return addresses


def generate(addresses, args):
    """Runs the load generator and returns its result."""
    settings = {"LOAD_ADDRESSES": ",".join(addresses), "LOAD_JOURNEYS": args.journeys, "LOAD_MINUTES": args.minutes,
                "LOAD_RATE": args.rate, "LOAD_RATE_MINUTES": args.rate_minutes, "LOAD_RECOVERIES": args.recoveries}
    command = ["docker", "exec"]
    for name, value in settings.items():
        command += ["-e", f"{name}={value}"]
    result = None
    with subprocess.Popen([*command, GENERATOR, "node", "/app/load.mjs"], stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, text=True) as process:
        for line in process.stdout:
            if line.startswith("LOAD-RESULT "):
                result = json.loads(line.removeprefix("LOAD-RESULT "))
            else:
                print(line, end="", flush=True)
    if process.returncode or result is None:
        raise RuntimeError(f"the load generator ended with {process.returncode} and no result")
    return result


def staff(sh, env):
    """The people of the throwaway stack who open the console's pages."""
    identity = {"realm": "kbi", "container": "keycloak", "audience": "console", "clients": {},
                "staff": {"load-reviewer": ["reviewer"], "load-auditor": ["auditor"],
                          "load-compliance": ["compliance"], "load-compliance-two": ["compliance"]}}
    deployed.identity_clients(sh, env, PROJECT, identity)
    return deployed.identity_staff(sh, env, PROJECT, identity)


def measure_pages(sh, env, ca, applications):
    """The console's pages as staff load them, with the queue and the waiting lists filled."""
    base = f"https://127.0.0.1:{env['GATEWAY_PORT']}"
    people = staff(sh, env)
    browsers = {name: sign_in(base, ca, name, factors) for name, factors in people.items()}
    print("load: staff are signed in; filling the queue and the waiting lists", flush=True)
    seed_cases(sh, env, WAITING_CASES)
    fill_waiting_lists(base, browsers["load-compliance"], browsers["load-compliance-two"], applications[:20])
    time.sleep(60)  # the gateway forgets the requests of the minute before
    return {
        "case queue": page_times(browsers["load-reviewer"], f"{base}/console/cases"),
        "audit search of one application": page_times(
            browsers["load-auditor"], f"{base}/console/audit?applicationId={applications[0]}"),
        "waiting legal holds": page_times(browsers["load-compliance"], f"{base}/console/holds"),
        "waiting blocklist imports": page_times(browsers["load-compliance-two"], f"{base}/console/blocklist"),
    }


def run(sh, images, args):
    env = None
    with tempfile.TemporaryDirectory(prefix="kbi-load-") as temporary:
        try:
            env, ca, identities = journey.environment(sh, images, temporary, terms=False)
            env["CONSOLE_REDIRECT_URL"] = f"https://127.0.0.1:{env['GATEWAY_PORT']}/console/callback"
            deployed.start_stack(sh, env, images, PROJECT, identities)
            deliver.compose(sh, env, "up", "-d", "--wait", "jaeger", project=PROJECT)
            addresses = start_generator(sh, env)
            print(f"load: stack {PROJECT} is up with {len(addresses)} client addresses", flush=True)
            added, stop = [], threading.Event()
            before = restarts(sh)
            sampler = threading.Thread(
                target=sample_traces, args=(f"http://127.0.0.1:{env['JAEGER_PORT']}", added, stop))
            sampler.start()
            try:
                load = generate(addresses, args)
            finally:
                stop.set()
                sampler.join()
            if not load["applications"]:
                print(json.dumps(load["failures"], indent=2))
                raise RuntimeError("no account was opened, so there is nothing to search")
            # Kept at once: the pages take further minutes, and the load is not measured twice.
            keep(load, added, args)
            try:
                pages = measure_pages(sh, env, ca, load["applications"])
            except (deliver.DeliveryError, RuntimeError, OSError) as error:
                print(f"load: the pages could not be measured: {error}")
                print_problems(sh, env)
                pages = {"the console's pages, not measured,": ([], 1)}
            results = judge(load, args.rate, added, pages, restarted_since(before, restarts(sh)))
            report(load, added, results, args)
            return 0 if all(met for *_, met in results) else 1
        except (deliver.DeliveryError, platform_local.PlatformError, subprocess.CalledProcessError,
                RuntimeError) as error:
            print(f"load: could not run: {error}")
            return 2
        finally:
            sh.run(["docker", "rm", "-f", GENERATOR], check=False)
            if env and not args.keep:
                deliver.compose(sh, env, "down", "-v", project=PROJECT)


def keep(load, added, args, results=()):
    REPORTS.mkdir(parents=True, exist_ok=True)
    (REPORTS / "load.json").write_text(json.dumps({
        "journeys": args.journeys, "minutes": args.minutes, "rate": args.rate, "load": load,
        "addedP50": percentile(added, 0.5), "addedP95": percentile(added, 0.95), "traces": len(added),
        "results": [{"what": what, "measured": measured, "target": target, "met": met}
                    for what, measured, target, met in results]}, indent=2) + "\n")


def print_problems(sh, env):
    """The last warnings and errors of the stack, which hold no value of a person (NFR-004)."""
    logs = deliver.compose(sh, env, "logs", "--no-color", project=PROJECT).stdout.splitlines()
    problems = [line[:600] for line in logs if '"ERROR"' in line and "opentelemetry" not in line]
    print("\n".join(["load: the last errors of the stack:", *problems[-30:]]))


def report(load, added, results, args):
    keep(load, added, args, results)
    print(f"\nload: {args.journeys} applications in {args.minutes} minutes, {load['total']} requests")
    for what, measured, target, met in results:
        print(f"  {'met   ' if met else 'MISSED'} {what}: {measured} (target {target})")
    if load["failures"]:
        print("load: failures by kind:")
        for message, count in sorted(load["failures"].items(), key=lambda item: -item[1])[:10]:
            print(f"  {count} x {message}")


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--image", action="append", default=[], metavar="SERVICE=REF")
    parser.add_argument("--journeys", type=int, default=1000)
    parser.add_argument("--minutes", type=int, default=60)
    parser.add_argument("--rate", type=int, default=50, help="status requests a second")
    parser.add_argument("--rate-minutes", type=int, default=10, help="for how long at that rate")
    parser.add_argument("--recoveries", type=int, default=50,
                        help="customers who replace their phone during the run (PRD-005 AC-022)")
    parser.add_argument("--keep", action="store_true", help="leave the stack running")
    args = parser.parse_args(argv)
    given = dict(entry.split("=", 1) for entry in args.image)
    services = journey.deployable()
    if unknown := [name for name in given if name not in services]:
        parser.error(f"unknown service {', '.join(unknown)}")
    if problem := resource_guard.problem(REPO):
        print(f"load: could not run: {problem}")
        return 2
    images = {}
    for name in services:
        images[name] = given.get(name, f"kbi-check/{name}:latest")
        if name not in given:
            journey.build(images[name], name)
    return run(deliver.Shell(), images, args)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
