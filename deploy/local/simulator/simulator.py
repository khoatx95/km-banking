"""Simulated providers for the integration service (PRD-002, DEC-024).

One program answers for every outside system of the local stack and of the tests. It is built into an
image of its own and is never part of a service image. It keeps everything in memory, holds only the
synthetic data that the tests send, and never logs a body.

Answers follow from the request, so that a test can choose them; README.md lists the rules. Faults
and the list of received requests are under /_control.
"""

import base64
import datetime
import hashlib
import hmac
import json
import os
import re
import socket
import ssl
import sys
import threading
import time
import urllib.parse
import urllib.request
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# A request is never larger than two images of the size the document service stores.
LARGEST = 25 * 1024 * 1024
KEPT_REQUESTS = 1000
KEPT_MESSAGES = 5000


class State:
    """What the simulator remembers, guarded by one lock."""

    def __init__(self):
        self.lock = threading.Lock()
        self.faults = []
        self.requests = []
        self.customers = {}  # identity number -> customer reference
        self.records = {}  # application ID -> records
        self.signings = {}  # signing reference -> {"digest", "signed", "at"}
        self.callbacks = []  # callbacks sent: {"signingReference", "status"}
        self.verifications = {}  # phone verification ID -> {"subjectId", "confirmed"}
        self.devices = {}  # application ID -> device key
        self.messages = []  # what a phone would have received: {"to", "text", "reference"}


STATE = State()


def today():
    return datetime.datetime.now(datetime.timezone.utc).date().isoformat()


def now():
    return datetime.datetime.now(datetime.timezone.utc).isoformat().replace("+00:00", "Z")


def ok(result=None, reference=None):
    answer = {"status": "OK", "providerReference": reference or "SIM-" + uuid.uuid4().hex[:20], "reasonCodes": []}
    if result is not None:
        answer["result"] = result
    return answer


def declined(reason):
    return {"status": "DECLINED", "providerReference": "SIM-" + uuid.uuid4().hex[:20], "reasonCodes": [reason]}


def records(customer=None, account=None, state=None, closed_on=None):
    return {"customerReference": customer, "accountReference": account, "accountState": state,
            "closedOn": closed_on}


def signed_hashes(security_object):
    """The synthetic security object is Base64 of the hash algorithm and the hash of each data group.

    A real one is a signed CMS structure; no signature is made or checked here.
    """
    try:
        signed = json.loads(base64.b64decode(security_object, validate=True))
        groups = [{"number": int(number), "hash": value} for number, value in signed["dataGroups"].items()]
        return (signed["hashAlgorithm"], groups) if groups else None
    except (ValueError, KeyError, TypeError, AttributeError):
        return None


def verify_chip(request, data):
    signed = signed_hashes(data["securityObject"])
    authentic = signed is not None and not data["documentNumber"].endswith("000")
    result = {"authentic": authentic, "method": "passive-authentication", "checkedAt": now()}
    if authentic:
        result["hashAlgorithm"], result["dataGroups"] = signed
    return ok(result)


def read_identity(request, data):
    if data["identityNumber"].endswith("000"):
        return declined("not-found")
    return ok({"fullName": "NGUYEN VAN TEST", "dateOfBirth": "1990-01-01", "nationality": "VN"})


def extract_text(request, data):
    # A synthetic card may name its number in a marker, so that each test person has their own.
    number = request.get("cardNumber") or "001090000001"
    return ok({"fields": {"fullName": "NGUYEN VAN TEST", "identityNumber": number},
               "confidence": 0.98, "modelVersion": "simulator-ocr-1"})


def match_faces(request, data):
    # Two synthetic images that name different faces do not match; without a name they do.
    score = 0.05 if len(request.get("faces") or []) > 1 else 0.97
    return ok({"score": score, "modelVersion": "simulator-face-1"})


def detect_attack(request, data):
    return ok({"score": 0.02, "modelVersion": "simulator-pad-1"})


def search(request, data):
    matches = []
    if "SANCTIONED" in data["fullName"].upper():
        matches.append({"list": "simulated-sanctions", "listVersion": today(), "score": 0.95,
                        "topic": "sanction"})
    return ok({"dataAsOf": now(), "matches": matches})


def sim_owner(request, data):
    number = data["phoneNumber"]
    return ok("MISMATCH" if number.endswith("0") else "NOT_AVAILABLE" if number.endswith("9") else "MATCH")


def deliver(to, text, reference):
    """Keep what the phone receives, for the test client (PRD-004): synthetic data only, in memory."""
    with STATE.lock:
        STATE.messages.append({"to": to, "text": text, "reference": reference})
        del STATE.messages[:-KEPT_MESSAGES]


def sms(request, data):
    if data["phoneNumber"].endswith("111"):
        return declined("undeliverable")
    deliver(data["phoneNumber"], data.get("text"), request.get("reference"))
    return ok()


def push(request, data):
    if data["deviceToken"].startswith("unregistered"):
        return declined("unregistered")
    deliver(data["deviceToken"], data.get("body"), request.get("reference"))
    return ok()


def received(address):
    with STATE.lock:
        return [message for message in STATE.messages if message["to"] == address]


def email(request, data):
    return declined("recipient-refused") if data["to"].startswith("refused@") else ok()


def find_customer(request, data):
    with STATE.lock:
        return ok(records(customer=STATE.customers.get(data["identityNumber"])))


def find_by_reference(request, data):
    with STATE.lock:
        return ok(STATE.records.get(request["applicationId"], records()))


def create_customer(request, data):
    with STATE.lock:
        customer = STATE.customers.setdefault(data["identityNumber"], "CUST-" + uuid.uuid4().hex[:12])
        found = STATE.records.setdefault(request["applicationId"], records())
        found["customerReference"] = customer
        return ok(dict(found))


def create_account(request, data):
    with STATE.lock:
        found = STATE.records.setdefault(request["applicationId"], records())
        found.update(customerReference=data["customerReference"],
                     accountReference=found["accountReference"] or "ACC-" + uuid.uuid4().hex[:12],
                     accountState="ACTIVE")
        return ok(dict(found))


def close(request, data):
    with STATE.lock:
        found = STATE.records.setdefault(request["applicationId"], records())
        found.update(customerReference=data["customerReference"], accountState="CLOSED", closedOn=today())
        return ok(dict(found))


def start_signing(request, data):
    reference = "SIG-" + uuid.uuid4().hex
    signed = not data["signerName"].upper().startswith("REFUSE")
    with STATE.lock:
        STATE.signings[reference] = {"digest": data["digest"], "signed": signed, "at": now()}
    if os.environ.get("SIMULATOR_CALLBACK_URL"):
        threading.Thread(target=call_back, args=(reference, signed), daemon=True).start()
    return ok(reference=reference)


def evidence(request, data):
    with STATE.lock:
        signing = STATE.signings.get(data["signingReference"])
    if signing is None or not signing["signed"]:
        return declined("not-signed")
    signature = hashlib.sha256(("simulated:" + signing["digest"]).encode()).hexdigest()
    return ok({"signature": signature, "certificateChain": ["simulated-signer", "simulated-root"],
               "signedAt": signing["at"]})


OPERATIONS = {
    "national-id/verify-chip": verify_chip,
    "national-id/read-identity": read_identity,
    "ekyc-vendor/extract-text": extract_text,
    "ekyc-vendor/match-faces": match_faces,
    "ekyc-vendor/detect-attack": detect_attack,
    "watchlist/search": search,
    "telco/sim-owner": sim_owner,
    "telco/sms": sms,
    "push/send": push,
    "email/send": email,
    "core-banking/find-customer": find_customer,
    "core-banking/find-by-reference": find_by_reference,
    "core-banking/create-customer": create_customer,
    "core-banking/create-account": create_account,
    "core-banking/close": close,
    "e-signature/start-signing": start_signing,
    "e-signature/evidence": evidence,
}


def send_code(data):
    """A code is never sent: every 6-digit code but 000000 is the right one."""
    verification = str(uuid.uuid4())
    expires = datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(minutes=3)
    with STATE.lock:
        # The same phone number is always the same subject; the number itself is not kept.
        STATE.verifications[verification] = {
            "subjectId": str(uuid.uuid5(uuid.NAMESPACE_URL, "tel:" + data["phoneNumber"])), "confirmed": False}
    return 201, {"verificationId": verification, "expiresAt": expires.isoformat().replace("+00:00", "Z")}


def confirm_code(verification, data):
    with STATE.lock:
        found = STATE.verifications.get(verification)
        if found is None:
            return 404, None
        if data["code"] == "000000":
            return 422, None
        found["confirmed"] = True
    return 204, None


def verified_subject(verification):
    with STATE.lock:
        found = STATE.verifications.get(verification)
    if found is None:
        return 404, None
    return (200, {"subjectId": found["subjectId"]}) if found["confirmed"] else (409, None)


def bind_device(application, data):
    with STATE.lock:
        if STATE.devices.setdefault(application, data["deviceKey"]) != data["deviceKey"]:
            return 409, None
    return 204, None


def identity(method, path, data):
    """The identity service's part that the onboarding orchestrator calls (DEC-025), until that service
    is built. It issues no step token: its key set is empty, so no customer step passes in the local stack."""
    parts = path.strip("/").split("/")
    if method == "GET" and parts == ["v1", "keys"]:
        return 200, {"keys": []}
    if method == "POST" and parts == ["v1", "phone-verifications"]:
        return send_code(data)
    if method == "POST" and len(parts) == 4 and parts[1] == "phone-verifications" and parts[3] == "attempts":
        return confirm_code(parts[2], data)
    if method == "GET" and len(parts) == 3 and parts[1] == "phone-verifications":
        return verified_subject(parts[2])
    if method == "PUT" and len(parts) == 4 and parts[1] == "applications" and parts[3] == "device-binding":
        return bind_device(parts[2], data)
    return 404, None


def signature(key, timestamp, body):
    return hmac.new(key.encode(), timestamp.encode() + b"." + body, hashlib.sha256).hexdigest()


def call_back(reference, signed):
    """Send the signed result of a signing, as a provider does, a few times until accepted."""
    body = json.dumps({"callbackId": "CB-" + uuid.uuid4().hex, "signingReference": reference,
                       "status": "SIGNED" if signed else "REFUSED"}).encode()
    context = None
    if os.environ.get("SIMULATOR_CALLBACK_CA"):
        context = ssl.create_default_context(cafile=os.environ["SIMULATOR_CALLBACK_CA"])
    for _ in range(5):
        time.sleep(float(os.environ.get("SIMULATOR_CALLBACK_DELAY", "1")))
        timestamp = str(int(time.time()))
        request = urllib.request.Request(os.environ["SIMULATOR_CALLBACK_URL"], data=body, method="POST", headers={
            "Content-Type": "application/json", "X-Provider-Timestamp": timestamp,
            "X-Provider-Signature": signature(os.environ.get("SIMULATOR_CALLBACK_KEY", ""), timestamp, body)})
        try:
            with urllib.request.urlopen(request, timeout=5, context=context):
                with STATE.lock:
                    STATE.callbacks.append({"signingReference": reference})
                return
        except OSError as failed:
            print(f"callback not accepted: {type(failed).__name__}", file=sys.stderr)


def card_number(body):
    """The identity number that a synthetic image of a card names, or None."""
    marker = re.search(rb"KBI-OCR:([0-9]{12})", body)
    return marker.group(1).decode() if marker else None


def faces(body):
    """The names of the faces in synthetic images; an image without a name counts as the empty one."""
    return sorted({name.decode() for name in re.findall(rb"KBI-FACE(?::([a-z0-9-]{1,40}))?", body)})


class PhoneHandler(BaseHTTPRequestHandler):
    """The phone's side: the messages sent to one number or device token. Served only on the network
    that the simulator shares with the test client, so that no service can read a one-time password."""

    protocol_version = "HTTP/1.1"
    timeout = 30

    def log_message(self, format, *args):
        # The request line names a phone number: it is not logged.
        pass

    def do_GET(self):
        url = urllib.parse.urlsplit(self.path)
        to = urllib.parse.parse_qs(url.query).get("to")
        status, document = (200, {"messages": received(to[0])}) if url.path == "/messages" and to else (404, None)
        body = b"" if document is None else json.dumps(document).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    timeout = 30

    def log_message(self, format, *args):
        # The default log line holds the request line only, never a body.
        sys.stderr.write("simulator: " + format % args + "\n")

    def reply(self, status, document=None, headers=()):
        body = b"" if document is None else json.dumps(document).encode()
        self.send_response(status)
        for name, value in headers:
            self.send_header(name, value)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def body(self):
        """The request body, of a known length or in chunks; None when it is too large."""
        if "chunked" in self.headers.get("Transfer-Encoding", "").lower():
            received = bytearray()
            while True:
                size = int(self.rfile.readline(100).split(b";")[0].strip(), 16)
                if size == 0:
                    self.rfile.readline(100)
                    return bytes(received)
                if len(received) + size > LARGEST:
                    return None
                received += self.rfile.read(size)
                self.rfile.readline(100)
        length = int(self.headers.get("Content-Length", "0"))
        return None if length > LARGEST else self.rfile.read(length)

    def identity(self, method, body=None):
        """An operation of the identity stand-in. Its caller signs in with a token of the stack's
        Keycloak, which this program cannot verify: it only refuses a request without one. The key set
        is public, as that of the real service."""
        if self.path != "/v1/keys" and not self.headers.get("Authorization", "").startswith("Bearer "):
            return self.reply(401)
        self.reply(*identity(method, self.path, json.loads(body) if body else None))

    def do_PUT(self):
        body = self.body()
        if body is None:
            self.close_connection = True
            return self.reply(413)
        self.identity("PUT", body)

    def do_GET(self):
        if self.path.startswith("/v1/"):
            self.identity("GET")
        elif self.path == "/health":
            self.reply(200, {"status": "UP"})
        elif self.path == "/_control/requests":
            with STATE.lock:
                self.reply(200, {"requests": STATE.requests, "callbacks": STATE.callbacks})
        else:
            self.reply(404)

    def do_DELETE(self):
        if self.path == "/_control":
            with STATE.lock:
                STATE.faults.clear()
                STATE.messages.clear()
                STATE.requests.clear()
                STATE.callbacks.clear()
            self.reply(204)
        else:
            self.reply(404)

    def do_POST(self):
        body = self.body()
        if body is None:
            self.close_connection = True
            return self.reply(413)
        if self.path == "/_control/faults":
            with STATE.lock:
                STATE.faults.append(json.loads(body))
            return self.reply(204)
        if self.path.startswith("/v1/"):
            return self.identity("POST", body)
        path = self.path.strip("/")
        operation = OPERATIONS.get(path)
        if operation is None:
            return self.reply(404)
        accepted = [value for value in os.environ.get("SIMULATOR_CREDENTIALS", "").split(",") if value]
        given = self.headers.get("Authorization", "").removeprefix("Bearer ")
        if not any(hmac.compare_digest(given.encode(), value.encode()) for value in accepted):
            return self.reply(401)
        multipart = self.headers.get("Content-Type", "").startswith("multipart/")
        request = ({"operationId": self.headers.get("X-Operation-Id"),
                    "applicationId": self.headers.get("X-Application-Id"),
                    "reference": self.headers.get("X-Message-Reference"),
                    "cardNumber": card_number(body), "faces": faces(body)}
                   if multipart else json.loads(body))
        with STATE.lock:
            # Names of the headers and fields only for what a test checks; no value of the data.
            headers = {name: self.headers.get(name) for name in
                       ("X-Operation-Id", "X-Application-Id", "X-Message-Reference")}
            STATE.requests.append({"path": path, "operationId": request.get("operationId"),
                                   "headers": headers, "fields": sorted(request.get("data") or {}),
                                   "connection": self.client_address[1],
                                   "reference": request.get("reference"), "bytes": len(body),
                                   "parts": body.count(b"Content-Disposition: form-data") if multipart else 0})
            del STATE.requests[:-KEPT_REQUESTS]
            fault = next((fault for fault in STATE.faults if fault.get("path") == path), None)
            if fault is not None:
                fault["count"] = fault.get("count", 1) - 1
                if fault["count"] <= 0:
                    STATE.faults.remove(fault)
        if fault is not None:
            time.sleep(fault.get("delayMs", 0) / 1000)
            if fault.get("malformed"):
                return self.reply(200, {"unexpected": True})
            if "status" in fault:
                retry = [("Retry-After", str(fault["retryAfter"]))] if "retryAfter" in fault else []
                return self.reply(fault["status"], headers=retry)
        self.reply(200, operation(request, request.get("data") or {}))


def main():
    server = ThreadingHTTPServer(("0.0.0.0", int(os.environ.get("SIMULATOR_PORT", "8443"))), Handler)
    servers = [server]
    if os.environ.get("SIMULATOR_PHONE_HOST"):
        # The name resolves to the address on the phone's network, so the others cannot reach it.
        address = socket.gethostbyname(os.environ["SIMULATOR_PHONE_HOST"])
        servers.append(ThreadingHTTPServer((address, int(os.environ.get("SIMULATOR_PHONE_PORT", "8444"))),
                                           PhoneHandler))
    if os.environ.get("SIMULATOR_TLS_CERT_FILE"):
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(os.environ["SIMULATOR_TLS_CERT_FILE"], os.environ["SIMULATOR_TLS_KEY_FILE"])
        for listening in servers:
            listening.socket = context.wrap_socket(listening.socket, server_side=True, do_handshake_on_connect=False)
    for listening in servers[1:]:
        threading.Thread(target=listening.serve_forever, daemon=True).start()
    server.serve_forever()


if __name__ == "__main__":
    main()
