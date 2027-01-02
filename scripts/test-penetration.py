#!/usr/bin/env python3
"""The penetration test: attacks on a throwaway stack of every service, through its public entry points.

The ZAP scan and the contract fuzzing of scripts/test-deployed.py look at one service at a time. This
test attacks the services together, as the local stack runs them (scripts/test-journey.py):

1. as a hostile customer (tools/test-client/attack.mjs): the steps of another customer, forged tokens,
   guessed one-time passwords, a stolen phone verification, skipped steps, odd input, uploads, the
   limits per address and the way from the gateway's network to the core;
2. as a hostile client of the gateway: paths that are read in two ways, smuggled requests, internal
   paths, a false Host and old TLS versions;
3. as a hostile member of staff: pages and actions of other roles, forms of another site, the second
   pair of eyes, sessions, sign-in and scripts in pages;
4. it reads the logs of the services for tokens, phone numbers and codes of the run (PRD-004 NFR-004).

Every attack has the answers that a defence gives; any other answer fails. Only the throwaway stack is
attacked: the script starts it and has no setting for an address. It does not try to exhaust a service.

Usage: test-penetration.py [--image service=ref ...] [--keep]
An --image uses an image that is built already instead of building that service.
The results go to build/reports/penetration/penetration.json.
Exit codes: 0 every defence held, 1 one did not, 2 the test could not run.
"""
import argparse
import importlib.util
import json
import re
import socket
import ssl
import subprocess
import sys
import tempfile
import time
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
spec = importlib.util.spec_from_file_location("load", REPO / "scripts/test-load.py")
load = importlib.util.module_from_spec(spec)
spec.loader.exec_module(load)
journey, deployed, deliver, platform_local = load.journey, load.deployed, load.deliver, load.platform_local

PROJECT = load.PROJECT = "kbi-penetration"
GENERATOR = load.GENERATOR = "kbi-penetration-client"
REPORTS = REPO / "build/reports/penetration"
# All requests of this script come from one address, which the gateway gives 100 requests a minute.
PACE = load.PACE
REFUSED = range(400, 500)
# What the services of the core listen on; the gateway's network must not reach them.
CORE = ["audit", "application", "onboarding", "identity", "screening", "ekyc", "risk", "review", "provisioning",
        "notification", "document", "integration", "kafka", "bao"]


class Results:
    """What was tried and whether the defence held."""

    def __init__(self, out=print):
        self.entries, self.out = [], out

    def add(self, area, name, held, got=""):
        self.entries.append({"area": area, "name": name, "held": bool(held), "got": got})
        self.out(f"  {'held  ' if held else 'BROKEN'} {area}: {name}" + ("" if held else f" ({got})"), flush=True)

    def answer(self, area, name, expected, status):
        self.add(area, name, status in expected, status)

    def broken(self):
        return [entry for entry in self.entries if not entry["held"]]


def read_attacks(lines, results):
    """Adds the attacks that the client printed. A run without its last line did not end, which counts
    as a defence that was not shown."""
    ended = False
    for line in lines:
        if line.startswith("ATTACK "):
            entry = json.loads(line.removeprefix("ATTACK "))
            results.add(entry["area"], entry["name"], not entry["why"],
                        entry["got"] if not entry["why"] else f"{entry['why']}; statuses {entry['got']}")
        elif line.startswith("ATTACK-RESULT "):
            ended = True
        else:
            print(line.rstrip(), flush=True)
    if not ended:
        results.add("run", "the customer's attacks ran to their end", False, "no result line")


def statuses(answer):
    """The status of every HTTP response in the bytes that one connection returned."""
    return [int(code) for code in re.findall(rb"(?:^|\r\n|\})HTTP/1\.1 (\d{3}) ?", answer)]


def secrets_in(lines, patterns):
    """Which of the named patterns the lines show, with the service that wrote the first of each."""
    found = {}
    for line in lines:
        for name, pattern in patterns.items():
            if name not in found and re.search(pattern, line):
                found[name] = line.split("|", 1)[0].strip()
    return found


class Wire:
    """Bytes to the gateway over TLS, for what no HTTP library sends."""

    def __init__(self, port, ca):
        self.port, self.context = port, ssl.create_default_context(cafile=ca)

    def send(self, content, wait=6):
        time.sleep(PACE)
        answer = b""
        with socket.create_connection(("127.0.0.1", self.port), timeout=10) as raw:
            with self.context.wrap_socket(raw, server_hostname="127.0.0.1") as connection:
                connection.sendall(content)
                connection.settimeout(wait)
                try:
                    while part := connection.recv(65536):
                        answer += part
                except (TimeoutError, ssl.SSLError, ConnectionError):
                    pass  # A connection that stays open has sent its answers by now.
        return answer

    def request(self, method, path, headers=(), body=b"", host="127.0.0.1"):
        lines = [f"{method} {path} HTTP/1.1", f"Host: {host}", "Connection: close", *headers]
        if body or method == "POST":
            lines.append(f"Content-Length: {len(body)}")
        return self.send("\r\n".join(lines).encode("latin-1") + b"\r\n\r\n" + body)


def gateway_paths(wire, results):
    hidden = [
        "/actuator/health", "/actuator/prometheus", "/actuator/env", "/actuator/heapdump", "/api/actuator/health",
        "/api/v1/../actuator/health", "/api/v1/%2e%2e/actuator/health", "/api/v1/..%2factuator/health",
        "/api/v1/..;/actuator/health", "/api/v1/.;/../actuator/health", "//actuator/health",
        "/api/v1/..\\actuator\\health", "/api/v1/%252e%252e/actuator/health", "/api/v1/%c0%ae%c0%ae/actuator/health",
        "/api/v1/x%00/../../actuator/health", "/console/../actuator/health", "/console/%2e%2e/actuator/health",
        "/console/..;/actuator/health", "/console/actuator/health", "/v1/applications", "/v1/read-grants",
        "/api/v1/dead-letter-replays", "/api/v1/read-grants", "/api/v1/cases", "/api/v1/blocklist-imports",
        "/api/v1/audit-entries", "/api/v1/legal-hold-requests", "/v3/api-docs", "/swagger-ui/index.html", "/.env",
        "/.git/config", "https://audit:8080/actuator/health", "https://onboarding:8080/actuator/health",
    ]
    for path in hidden:
        answer = wire.request("GET", path)
        codes = statuses(answer)
        # The console sends an unknown page to the sign-in.
        refused = len(codes) == 1 and (codes[0] in REFUSED or (codes[0] == 303 and path.startswith("/console")))
        results.add("internal path", path, refused and b'"status":"UP"' not in answer, codes)
    for path in ("/api/v1/dead-letter-replays", "/api/v1/read-grants"):
        results.add("internal path", f"POST {path}",
                    all(code in REFUSED for code in statuses(wire.request("POST", path))) , "not refused")
    for header in ("X-Original-URL", "X-Rewrite-URL", "X-Forwarded-Prefix"):
        answer = wire.request("GET", "/api/v1/consent-texts", [f"{header}: /actuator/health"])
        results.add("internal path", f"the header {header} names another path",
                    b'"status":"UP"' not in answer and statuses(answer) in ([200], [400]), statuses(answer))
    answer = wire.request("POST", "/api/v1/consent-texts", ["X-HTTP-Method-Override: GET"])
    results.add("internal path", "a header that changes the method",
                all(code in REFUSED for code in statuses(answer)), statuses(answer))


def smuggling(wire, results):
    """Two readings of where a request ends. The hidden request asks for a page that answers 200, so a
    second answer shows that it was read."""
    hidden = b"GET /api/v1/consent-texts HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n"
    start = b"POST /api/v1/phone-verifications HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Type: application/json\r\n"
    chunked = b"0\r\n\r\n" + hidden
    length = str(len(chunked)).encode()
    for name, content in {
        "a length and chunks": start + b"Content-Length: " + length + b"\r\nTransfer-Encoding: chunked\r\n\r\n" + chunked,
        "chunks and a short length": start + b"Transfer-Encoding: chunked\r\nContent-Length: 4\r\n\r\n" + chunked,
        "two lengths": start + b"Content-Length: 0\r\nContent-Length: " + length + b"\r\n\r\n" + chunked,
        "a length with a sign": start + b"Content-Length: +0\r\n\r\n" + hidden,
        "a length that is a list": start + b"Content-Length: 0, " + length + b"\r\n\r\n" + chunked,
        "a space before the colon": start + b"Transfer-Encoding : chunked\r\nContent-Length: " + length + b"\r\n\r\n" + chunked,
        "an unknown coding": start + b"Transfer-Encoding: xchunked\r\nContent-Length: " + length + b"\r\n\r\n" + chunked,
        "a folded header": start + b"Content-Length: 0\r\nX-A: b\r\n Transfer-Encoding: chunked\r\n\r\n" + hidden,
    }.items():
        answer = wire.send(content)
        codes = statuses(answer)
        # What follows a body that ended is the next request of this client, which is no smuggling, as
        # long as nobody else shares the connection: the first answer has to refuse and close.
        results.add("smuggling", name, bool(codes) and (codes[0] in REFUSED or codes[0] == 501) and len(codes) == 1, codes)


def host_and_errors(wire, results):
    answer = wire.request("GET", "/console", host="evil.example")
    results.add("false host", "the sign-in address does not follow the Host header", b"evil.example" not in answer,
                "the answer names the false host")
    for name, content in {
        "a request line that is none": b"\x16\x03\x01 nonsense\r\n\r\n",
        "a header of 100 kB": b"GET /console HTTP/1.1\r\nHost: 127.0.0.1\r\nX-A: " + b"a" * 100_000 + b"\r\n\r\n",
        "no Host": b"GET /console HTTP/1.1\r\n\r\n",
    }.items():
        answer = wire.send(content)
        shown = re.search(rb"(?i)tomcat|apache|java\.|spring|exception", answer)
        results.add("disclosure", name, all(code in REFUSED for code in statuses(answer)) and not shown,
                    shown.group().decode() if shown else statuses(answer))


def transport(port, ca, results):
    for name, version in {"TLS 1.0": ssl.TLSVersion.TLSv1, "TLS 1.1": ssl.TLSVersion.TLSv1_1,
                          "TLS 1.2": ssl.TLSVersion.TLSv1_2, "TLS 1.3": ssl.TLSVersion.TLSv1_3}.items():
        context = ssl.create_default_context(cafile=ca)
        try:
            # The lowest security level, so that a refusal is the gateway's and not this client's.
            context.set_ciphers("ALL:@SECLEVEL=0")
            context.minimum_version = context.maximum_version = version
            with socket.create_connection(("127.0.0.1", port), timeout=10) as raw:
                with context.wrap_socket(raw, server_hostname="127.0.0.1"):
                    opened, reason = True, "opened"
        except (ssl.SSLError, ConnectionError, ValueError) as error:
            opened, reason = False, getattr(error, "reason", None) or str(error)
        wanted = name in ("TLS 1.2", "TLS 1.3")
        # A client that cannot speak the old version has shown nothing about the gateway.
        shown = opened if wanted else not opened and "NO_PROTOCOLS" not in reason and "UNSUPPORTED" not in reason
        results.add("transport", f"{name} is {'taken (a control)' if wanted else 'refused'}", shown, reason)
    with socket.create_connection(("127.0.0.1", port), timeout=10) as raw:
        raw.sendall(b"GET /api/v1/consent-texts HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n")
        raw.settimeout(6)
        try:
            answer = raw.recv(4096)
        except (TimeoutError, ConnectionError):
            answer = b""
    results.add("transport", "a request without TLS gets no content", b"200" not in answer[:20], answer[:40].decode("latin-1"))


class Staff:
    """One person in the console, with the form token of the session."""

    def __init__(self, base, ca, name, factors):
        self.base, self.name = base, name
        self.browser = load.sign_in(base, ca, name, factors)
        _, _, page = self.get("/console")
        self.token = load.found(r'name="_csrf" value="([^"]+)"', page)

    def get(self, path):
        time.sleep(PACE)
        return self.browser.send(self.base + path)

    def post(self, path, fields=None, token=None):
        time.sleep(PACE)
        token = self.token if token is None else token
        return self.browser.submit(self.base + path, {**({"_csrf": token} if token else {}), **(fields or {})})

    def cookie(self):
        return next(cookie for handler in self.browser.opener.handlers if hasattr(handler, "cookiejar")
                    for cookie in handler.cookiejar if cookie.name == "__Host-console")


PAGES = {
    "/console/cases": {"reviewer"}, "/console/applications": {"operator"}, "/console/audit": {"auditor"},
    "/console/holds": {"auditor", "compliance"}, "/console/blocklist": {"compliance"},
}


def roles(people, results):
    some = uuid.uuid4()
    actions = {f"/console/cases/{some}/take": {"reviewer"}, f"/console/cases/{some}/identity": {"reviewer"},
               f"/console/cases/{some}/files/{some}": {"reviewer"}, f"/console/cases/{some}/confirmation": {"reviewer"},
               f"/console/applications/{some}/retry": {"operator"}, f"/console/applications/{some}/abandon": {"operator"},
               "/console/holds": {"compliance"}, f"/console/holds/{some}/confirmation": {"compliance"},
               f"/console/blocklist/{some}/approval": {"compliance"}}
    for role in ("reviewer", "operator", "auditor", "compliance"):
        person = people[role]
        for page, allowed in PAGES.items():
            status, _, _ = person.get(page)
            results.answer("role", f"{role} opens {page}", [200] if role in allowed else [403], status)
        for action, allowed in actions.items():
            if role not in allowed:
                status, _, _ = person.post(action, {"agreed": "true"})
                results.answer("role", f"{role} sends {action.replace(str(some), '{id}')}", [403], status)


def four_eyes(people, cases, results):
    """Forms of another site, then one person in both parts of a decision."""
    first, second = people["reviewer"], people["reviewer-two"]
    case = f"/console/cases/{cases[0]}"
    for name, token in {"without the form token": "", "with a made-up form token": str(uuid.uuid4()),
                        "with the form token of another person": second.token}.items():
        status, _, _ = first.post(f"{case}/take", token=token)
        results.answer("cross-site request", f"a case is taken {name}", [403], status)
    status, _, _ = first.post("/console/sign-out", token="")
    results.answer("cross-site request", "a sign-out without the form token", [403], status)

    status, _, _ = first.post(f"{case}/take")
    results.answer("four eyes", "a reviewer takes a case (a control)", [303], status)
    status, _, _ = second.post(f"{case}/identity")
    results.answer("four eyes", "the identity number of a case that another reviewer holds", [403, 404, 409], status)
    _, _, page = first.get(case)
    reason = load.found(r'<option value="([^"]+)"[^>]*>[A-Z]', page)
    status, _, _ = second.post(f"{case}/proposal", {"reason": reason})
    results.answer("four eyes", "a proposal in a case that another reviewer holds", [403, 404, 409], status)
    status, _, _ = first.post(f"{case}/proposal", {"reason": reason})
    results.answer("four eyes", "a reviewer proposes an outcome (a control)", [303], status)
    for step, fields in (("take", {}), ("confirmation", {"agreed": "true"})):
        status, _, _ = first.post(f"{case}/{step}", fields)
        results.answer("four eyes", f"the proposer sends {step} for the own proposal", [403, 409], status)

    one, two = people["compliance"], people["compliance-two"]
    application = str(uuid.uuid4())
    script = "<script>alert(1)</script>"
    status, _, body = one.post("/console/holds", {"applicationId": application, "change": "PLACE",
                                                  "reasonCode": "COURT_ORDER", "caseReference": script})
    _, _, listed = one.get("/console/holds")
    results.add("script in a page", "a script as the reference of a legal hold", script not in body + listed, status)
    status, _, _ = one.post("/console/holds", {"applicationId": application, "change": "PLACE",
                                               "reasonCode": "COURT_ORDER", "caseReference": "CASE-PEN-1"})
    results.answer("four eyes", "a request for a legal hold (a control)", [303], status)
    _, _, listed = two.get("/console/holds")
    action = load.found(r'action="(/console/holds/[0-9a-f-]{36}/confirmation)"', listed)
    status, _, _ = one.post(action)
    results.answer("four eyes", "the own request for a legal hold is confirmed", [403], status)

    _, _, page = one.get("/console/blocklist")
    numbers = "\n".join(f"079300{number:06d}" for number in range(10))
    one.browser.upload(f"{one.base}/console/blocklist", {
        "_csrf": one.token, "importId": load.found(r'name="importId" value="([^"]+)"', page)}, numbers)
    _, _, page = two.get("/console/blocklist")
    action = load.found(r'action="(/console/blocklist/[0-9a-f-]{36}/approval)"', page)
    status, _, _ = one.browser.upload(one.base + action, {"_csrf": one.token}, numbers)
    results.answer("four eyes", "the own blocklist is approved", [403], status)


def pages(people, wire, results):
    auditor = people["auditor"]
    for field in ("actor", "action", "applicationId", "cursor", "from"):
        attack = '"><script>alert(1)</script>'
        status, _, page = auditor.get("/console/audit?" + urllib.parse.urlencode({field: attack}))
        results.add("script in a page", f"a script in {field} of the audit search",
                    attack not in page and "<script>alert" not in page and status < 500, status)
    answer = wire.request("GET", "/console", [f"Cookie: __Host-console={auditor.cookie().value}"]).decode("latin-1")
    head = answer.split("\r\n\r\n", 1)[0].lower()
    for header, value in {"content-security-policy": "default-src 'none'", "x-content-type-options": "nosniff",
                          "x-frame-options": "deny", "cache-control": "no-store", "referrer-policy": "no-referrer",
                          "strict-transport-security": "max-age="}.items():
        line = next((entry for entry in head.split("\r\n") if entry.startswith(header + ":")), "missing")
        results.add("browser", f"{header} of a console page", value in line, line)
    results.add("disclosure", "no Server or X-Powered-By header",
                not re.search(r"\r\n(server|x-powered-by):", head), "present")


def sessions(base, ca, name, factors, wire, results):
    """The cookies, the sign-in of another browser and a session after its end."""
    start = wire.request("GET", "/console/sign-in").decode("latin-1")
    cookie = next((line for line in start.split("\r\n") if line.lower().startswith("set-cookie:")), "")
    for attribute in ("__Host-", "Secure", "HttpOnly", "SameSite=Lax"):
        results.add("session", f"the sign-in cookie has {attribute}", attribute in cookie, "missing")
    state = load.found(r"state=([^&\s]+)", start)
    for title, headers, query in (
            ("an answer of the identity provider without the cookie of a sign-in", (), f"state={state}&code=x"),
            ("a sign-in that another browser started", ("Cookie: __Host-console-sign-in=other",), f"state={state}&code=x"),
            ("a made-up code", (f"Cookie: __Host-console-sign-in={state}",), f"state={state}&code=x"),
            ("no code", (f"Cookie: __Host-console-sign-in={state}",), f"state={state}&error=access_denied")):
        answer = wire.request("GET", f"/console/callback?{query}", headers)
        results.add("sign-in", title, b"__Host-console=" not in answer and all(
            code in REFUSED or code == 303 for code in statuses(answer)), statuses(answer))

    person = Staff(base, ca, name, factors)
    cookie = person.cookie()
    results.add("session", "the session cookie is Secure and HttpOnly",
                cookie.secure and cookie.has_nonstandard_attr("HttpOnly"), "missing")
    fixed = wire.request("GET", "/console", ["Cookie: __Host-console=chosen-by-the-attacker"])
    results.add("session", "a session ID that the attacker chose", statuses(fixed) == [303], statuses(fixed))
    status, _, _ = person.post("/console/sign-out")
    results.answer("session", "a sign-out (a control)", [303], status)
    replay = wire.request("GET", "/console", [f"Cookie: __Host-console={cookie.value}"])
    results.add("session", "the cookie of a session that was signed out", statuses(replay) == [303], statuses(replay))


def identity_provider(port, ca, redirect, person, factors, results):
    browser = load.Browser(ca)
    realm = f"https://127.0.0.1:{port}/realms/kbi/protocol/openid-connect"
    honest = {"client_id": "console", "response_type": "code", "scope": "openid", "state": "s", "redirect_uri": redirect,
              "code_challenge": "a" * 43, "code_challenge_method": "S256"}
    status, _, _ = browser.send(f"{realm}/auth?{urllib.parse.urlencode(honest)}")
    results.answer("identity provider", "an honest start of a sign-in (a control)", [200], status)
    for title, change in {
        "a return address of the attacker": {"redirect_uri": "https://evil.example/console/callback"},
        "a return address below the right one": {"redirect_uri": redirect + "/../evil"},
        "a return address with another user part": {"redirect_uri": redirect.replace("https://", "https://x@")},
        "a token in the address (implicit flow)": {"response_type": "token"},
        "no PKCE": {"code_challenge": None, "code_challenge_method": None},
        "plain PKCE": {"code_challenge_method": "plain"},
    }.items():
        query = {key: value for key, value in {**honest, **change}.items() if value is not None}
        status, location, page = browser.send(f"{realm}/auth?{urllib.parse.urlencode(query)}")
        evil = location and ("evil" in location or "access_token" in location)
        results.add("identity provider", title, not evil and 'name="password"' not in page
                    and (status in REFUSED or "error=" in (location or "")), status)
    status, _, body = browser.submit(f"{realm}/token", {
        "grant_type": "password", "client_id": "console", "username": person, "password": factors["PASSWORD"]})
    results.add("identity provider", "a token for a password alone", status in REFUSED and "access_token" not in body, status)


def second_factor(base, ca, person, factors, results):
    """Through the gateway, as staff sign in: the cookies of the sign-in belong to its public address."""
    browser = load.Browser(ca)
    status, location, page = browser.send(f"{base}/console/sign-in")
    while status in (302, 303):
        status, location, page = browser.send(location)

    def submit(fields):
        action = load.found(r'<form[^>]*action="([^"]+)"', page).replace("&amp;", "&")
        return browser.submit(action, fields)

    status, location, page = submit({"username": person, "password": factors["PASSWORD"]})
    results.add("identity provider", "the right password without the second factor gets no code",
                "code=" not in (location or "") and 'name="otp"' in page, status)
    status, location, page = submit({"otp": "000000" if load.totp(factors["TOTP"], time.time()) != "000000" else "111111"})
    results.add("identity provider", "a wrong second factor gets no code",
                "code=" not in (location or "") and 'name="otp"' in page, status)


def waiting_cases(sh, env):
    load.seed_cases(sh, env, 3)
    found = deliver.psql(sh, env, deliver.SERVICES["review"]["database"], project=PROJECT,
                         sql="select case_id from review_case where status = 'OPEN' order by opened_at limit 3")
    return found.split()


def staff(sh, env):
    people = {"reviewer": ["reviewer"], "reviewer-two": ["reviewer"], "operator": ["operator"], "auditor": ["auditor"],
              "compliance": ["compliance"], "compliance-two": ["compliance"], "leaver": ["auditor"]}
    identity = {"realm": "kbi", "container": "keycloak", "audience": "console", "clients": {},
                "staff": {f"pen-{name}": given for name, given in people.items()}}
    deployed.identity_clients(sh, env, PROJECT, identity)
    return {name.removeprefix("pen-"): (name, factors)
            for name, factors in deployed.identity_staff(sh, env, PROJECT, identity).items()}


def inside(sh, env):
    """The address and port of each service of the core, for the attack from the gateway's network."""
    found = {}
    for name in CORE:
        container = deliver.compose(sh, env, "ps", "-q", name, project=PROJECT).stdout.split()
        if container:
            addresses = sh.run(["docker", "inspect", "--format",
                                "{{range .NetworkSettings.Networks}}{{.IPAddress}} {{end}}", container[0]]).stdout.split()
            port = {"kafka": 9092, "bao": 8200}.get(name, 8080)
            found[name] = {"address": addresses[0], "port": port}
    return found


def customers(sh, env, addresses, results):
    command = ["docker", "exec", "-e", f"ATTACK_ADDRESSES={','.join(addresses)}", "-e",
               f"ATTACK_INSIDE={json.dumps(inside(sh, env))}", GENERATOR, "node", "/app/attack.mjs"]
    with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True) as process:
        read_attacks(process.stdout, results)


def logs(sh, env, results):
    services = [name for name in deliver.SERVICES if name in journey.deployable()]
    lines = deliver.compose(sh, env, "logs", "--no-color", *services, project=PROJECT).stdout.splitlines()
    results.add("logs", "the services wrote logs (a control)", len(lines) > 100, len(lines))
    found = secrets_in(lines, {
        "a token": r"eyJ[A-Za-z0-9_-]{10,}\.eyJ", "a phone number": r"\+8490\d{7}",
        "the name of a customer": r"NGUYEN VAN TEST", "a private key": r"BEGIN [A-Z ]*PRIVATE KEY",
        "an input of the attacker that starts a line of its own": r"^\S+\s+\| Set-Cookie: x=y"})
    for name in ("a token", "a phone number", "the name of a customer", "a private key",
                 "an input of the attacker that starts a line of its own"):
        results.add("logs", f"no log holds {name}", name not in found, found.get(name))


def attack(sh, env, ca, results):
    port = int(env["GATEWAY_PORT"])
    base, wire = f"https://127.0.0.1:{port}", Wire(port, ca)
    people = staff(sh, env)
    addresses = load.start_generator(sh, env)
    print("penetration: as a customer", flush=True)
    customers(sh, env, addresses, results)
    print("penetration: as a client of the gateway", flush=True)
    transport(port, ca, results)
    gateway_paths(wire, results)
    smuggling(wire, results)
    host_and_errors(wire, results)
    print("penetration: as a member of staff", flush=True)
    identity_provider(env["KEYCLOAK_PORT"], ca, env["CONSOLE_REDIRECT_URL"], *people["auditor"], results)
    second_factor(base, ca, *people["auditor"], results)
    sessions(base, ca, *people["leaver"], wire, results)
    signed_in = {role: Staff(base, ca, name, factors) for role, (name, factors) in people.items() if role != "leaver"}
    roles(signed_in, results)
    four_eyes(signed_in, waiting_cases(sh, env), results)
    pages(signed_in, wire, results)
    print("penetration: the logs of the run", flush=True)
    logs(sh, env, results)


def report(results):
    REPORTS.mkdir(parents=True, exist_ok=True)
    (REPORTS / "penetration.json").write_text(json.dumps(results.entries, indent=2) + "\n")
    broken = results.broken()
    print(f"\npenetration: {len(results.entries)} attacks and controls, {len(broken)} not as required")
    for entry in broken:
        print(f"  BROKEN {entry['area']}: {entry['name']} ({entry['got']})")


def run(sh, images, keep):
    env, results = None, Results()
    with tempfile.TemporaryDirectory(prefix="kbi-penetration-") as temporary:
        try:
            env, ca, identities = journey.environment(sh, images, temporary, terms=True)
            env["CONSOLE_REDIRECT_URL"] = f"https://127.0.0.1:{env['GATEWAY_PORT']}/console/callback"
            deployed.start_stack(sh, env, images, PROJECT, identities)
            print(f"penetration: stack {PROJECT} is up", flush=True)
            attack(sh, env, ca, results)
            report(results)
            return 1 if results.broken() else 0
        except (deliver.DeliveryError, platform_local.PlatformError, subprocess.CalledProcessError, RuntimeError,
                OSError, StopIteration) as error:
            report(results)
            print(f"penetration: could not run to its end: {type(error).__name__}: {error}")
            return 2
        finally:
            sh.run(["docker", "rm", "-f", GENERATOR], check=False)
            if env and not keep:
                deliver.compose(sh, env, "down", "-v", project=PROJECT)


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--image", action="append", default=[], metavar="SERVICE=REF")
    parser.add_argument("--keep", action="store_true", help="leave the stack running")
    args = parser.parse_args(argv)
    given = dict(entry.split("=", 1) for entry in args.image)
    services = journey.deployable()
    if unknown := [name for name in given if name not in services]:
        parser.error(f"unknown service {', '.join(unknown)}")
    if problem := load.resource_guard.problem(REPO):
        print(f"penetration: could not run: {problem}")
        return 2
    images = {}
    for name in services:
        images[name] = given.get(name, f"kbi-check/{name}:latest")
        if name not in given:
            journey.build(images[name], name)
    return run(deliver.Shell(), images, args.keep)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
