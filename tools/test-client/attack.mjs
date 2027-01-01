// Attacks the app's API through the gateway of a throwaway stack, as a hostile customer would
// (scripts/test-penetration.py). Like the rest of the test client it knows one address, the gateway of
// the local stack, and no setting changes it. An honest customer is attacked along the way and has to
// reach an open account at the end.
//
// It prints one line for each attack: what was tried and the statuses that came back; never a code, a
// token or a value of a person.
import { createHmac, generateKeyPairSync, randomUUID, sign } from "node:crypto";
import { createConnection } from "node:net";
import { setTimeout as sleep } from "node:timers/promises";
import { app, exchange, GATEWAY, messages, ORIGIN } from "./app.mjs";
import { image, phoneNumber } from "./captures.mjs";
import { Phone } from "./phone.mjs";
import { verdict } from "./verdict.mjs";

const ADDRESSES = process.env.ATTACK_ADDRESSES.split(",");
// Service names and addresses that the network of the gateway must not reach.
const INSIDE = JSON.parse(process.env.ATTACK_INSIDE ?? "{}");
const NOT_MINE = [404]; // PRD-001 FR-012: an application of another customer does not exist.
const NO_TOKEN = [401];
const REFUSED = [400, 401, 403, 404, 405, 409, 410, 411, 413, 415, 422, 429];
const PROGRESS = (text) => console.log(`attack: ${text}`);

let held = 0;
let broken = 0;
function record(area, name, result) {
  if (result.why) broken++;
  else held++;
  console.log(`ATTACK ${JSON.stringify({ area, name, ...result })}`);
}
const judge = (area, name, expected, ...answers) => record(area, name, verdict(expected, answers));
const claim = (area, name, holds, got) => record(area, name, { got, why: holds ? "" : "not as required" });

// Each request comes from the next address, so that the limit per address stops the one attack that is
// about it and no other. The first two addresses are kept for that one, the next two for the customers.
let turn = 0;
const next = () => ADDRESSES[4 + (turn++ % (ADDRESSES.length - 4))];

/** One request to the app's API; nothing is repeated and every status is an answer. */
function call(method, path, { token, json, raw, type, key, headers = {}, from = next() } = {}) {
  const sent = { ...headers };
  let body = raw;
  if (json !== undefined) {
    body = Buffer.from(JSON.stringify(json), "utf8");
    sent["content-type"] = "application/json";
  }
  if (type) sent["content-type"] = type;
  if (token) sent.authorization = `Bearer ${token}`;
  if (key) sent["idempotency-key"] = key;
  if (body) sent["content-length"] = body.length;
  return exchange(`${GATEWAY}/api/v1${path}`, method, sent, body, from);
}
const parsed = (answer) => JSON.parse(answer.text);
const json = (value) => Buffer.from(JSON.stringify(value)).toString("base64url");

/** Asks for a code and returns its verification and the code that the phone received. */
async function codeSent(number = phoneNumber()) {
  const answer = await call("POST", "/phone-verifications", { json: { phoneNumber: number } });
  if (answer.status !== 201) throw new Error(`no code was sent: ${answer.status}`);
  for (let tries = 0; tries < 60; tries++) {
    for (const message of await messages(number)) {
      const code = /\b[0-9]{6}\b/.exec(message.text ?? "");
      if (code) return { verification: parsed(answer).verificationId, code: code[0] };
    }
    await sleep(500);
  }
  throw new Error("no code arrived");
}
const attempt = (verification, code) =>
  call("POST", `/phone-verifications/${verification}/attempts`, { json: { code } });
const wrong = (code) => String((Number(code) + 1) % 1_000_000).padStart(6, "0");

/** Every step of a customer, with a body that the step would take from its owner. */
function steps(phone, { purpose, version }) {
  const digest = "0".repeat(64);
  return [
    ["GET", "", {}],
    ["POST", "/consents", { json: { purpose, textVersion: version } }],
    ["POST", "/data", { json: { values: { occupation: "Attacker" } } }],
    ["POST", "/passkey-options", {}],
    ["POST", "/passkeys", { json: phone.register("x".repeat(43), "localhost", ORIGIN) }],
    ["POST", "/submissions", {}],
    ["GET", "/terms", {}],
    ["POST", "/terms-acceptances", { json: { version: "local-1", digest } }],
    ["POST", "/cancellations", {}],
    ["PUT", "/push-target", { json: { deviceToken: "attacker" } }],
    ["POST", `/messages/${randomUUID()}/receipt`, {}],
    ["PUT", `/files/${randomUUID()}?kind=ID_FRONT`, { raw: image("KBI-FACE"), type: "image/png" }],
  ];
}
const title = (method, path) => `${method} ${path.replace(/[0-9a-f-]{36}/, "{id}") || "status"}`;

async function otherCustomers(victim, attacker) {
  // A consent to a text that is not the current one is refused before anyone looks at the owner.
  const { texts } = parsed(await call("GET", "/consent-texts"));
  for (const [method, path, options] of steps(attacker.phone, texts[0])) {
    const key = method === "POST" ? randomUUID() : undefined;
    judge("object access", `${title(method, path)} of another customer`, NOT_MINE,
      await call(method, victim.path + path, { ...options, key, token: attacker.token }));
    judge("authentication", `${title(method, path)} without a token`, NO_TOKEN,
      await call(method, victim.path + path, { ...options, key }));
  }
}

async function forgedTokens(victim, attacker) {
  const [header, payload, signature] = attacker.token.split(".");
  const claims = JSON.parse(Buffer.from(payload, "base64url"));
  const original = JSON.parse(Buffer.from(header, "base64url"));
  const stolen = json({ ...claims, app: victim.path.split("/").pop() });
  const own = generateKeyPairSync("ec", { namedCurve: "P-256" });
  const signed = (head, body) => {
    const content = `${json(head)}.${body}`;
    const made = sign("sha256", Buffer.from(content), { key: own.privateKey, dsaEncoding: "ieee-p1363" });
    return `${content}.${made.toString("base64url")}`;
  };
  const symmetric = `${json({ ...original, alg: "HS256" })}.${stolen}`;
  const tokens = {
    "the application changed in a signed token": `${header}.${stolen}.${signature}`,
    "no algorithm and no signature": `${json({ alg: "none" })}.${stolen}.`,
    "the signature left out": `${header}.${stolen}.`,
    "an all-zero ECDSA signature": `${header}.${stolen}.${Buffer.alloc(64).toString("base64url")}`,
    "HS256 in place of ES256": `${symmetric}.${createHmac("sha256", "secret").update(symmetric).digest("base64url")}`,
    "a key of the attacker under the known key ID": signed(original, stolen),
    "a key of the attacker inside the header":
      signed({ ...original, jwk: own.publicKey.export({ format: "jwk" }) }, stolen),
    "a key address of the attacker": signed({ ...original, jku: "https://gateway:8080/keys" }, stolen),
    "a key ID that is a path": signed({ ...original, kid: "../../../../dev/null" }, stolen),
    "no token at all": "x",
  };
  for (const [name, token] of Object.entries(tokens)) {
    judge("forged token", name, NO_TOKEN, await call("GET", victim.path, { token }));
  }
}

async function oneTimePasswords() {
  const first = await codeSent();
  const guesses = [];
  for (let guess = 0; guess < 5; guess++) guesses.push(await attempt(first.verification, wrong(first.code)));
  judge("one-time password", "five wrong codes", [422, 410], ...guesses);
  judge("one-time password", "the right code after five wrong ones", [410, 404, 409, 422],
    await attempt(first.verification, first.code));

  // At the same time: more guesses than allowed must not be judged because none has been counted yet.
  const second = await codeSent();
  const parallel = await Promise.all(Array.from({ length: 30 }, () => attempt(second.verification, wrong(second.code))));
  const judged = parallel.filter((answer) => answer.status === 422).length;
  claim("one-time password", "30 wrong codes at the same time: at most 5 are judged", judged <= 5, [judged]);
  judge("one-time password", "the right code after 30 at the same time", [410, 404, 409, 422],
    await attempt(second.verification, second.code));

  const number = phoneNumber();
  const sends = [];
  for (let send = 0; send < 6; send++) {
    sends.push(await call("POST", "/phone-verifications", { json: { phoneNumber: number } }));
  }
  judge("one-time password", "the sixth code to one number in an hour", [429], sends[5]);

  const unconfirmed = await codeSent();
  judge("one-time password", "an application for a number that is not confirmed", REFUSED,
    await call("POST", "/applications", {
      key: randomUUID(), json: { phoneVerificationId: unconfirmed.verification, deviceKey: new Phone().deviceKey } }));
}

async function takeOver() {
  const { verification, code } = await codeSent();
  await attempt(verification, code);
  const phone = new Phone();
  const thief = new Phone();
  const key = randomUUID();
  const start = (device, used, more = {}) => call("POST", "/applications", {
    key: used, json: { phoneVerificationId: verification, deviceKey: device.deviceKey, ...more } });
  const both = await Promise.all([start(phone, key), start(phone, randomUUID()), start(phone, randomUUID())]);
  const made = new Set(both.filter((answer) => answer.status < 300).map((answer) => parsed(answer).applicationId));
  claim("business rule", "three starts at the same time make one application", made.size === 1,
    both.map((answer) => answer.status));
  const own = `/applications/${[...made][0]}`;

  judge("take-over", "another device under the same idempotency key", REFUSED, await start(thief, key));
  judge("take-over", "another device with the used phone verification", REFUSED, await start(thief, randomUUID()));

  const challenge = async (path) => parsed(await call("POST", `${path}/challenges`));
  const answerWith = (path, asked, device) => call("POST", `${path}/step-tokens`, {
    json: { challengeId: asked.challengeId, signature: device.sign(asked.challenge) } });
  judge("take-over", "a challenge signed by another device", REFUSED, await answerWith(own, await challenge(own), thief));
  const once = await challenge(own);
  const used = await Promise.all(Array.from({ length: 10 }, () => answerWith(own, once, phone)));
  const tokens = used.filter((answer) => answer.status === 201).length;
  claim("take-over", "one challenge answered ten times at once gives one token", tokens === 1, [tokens]);
  judge("take-over", "a challenge that was used", REFUSED, await answerWith(own, once, phone));
  return { own, phone, answerWith, challenge };
}

// On an application of its own, because a replacement cancels it: every later step of a cancelled
// application is refused, and the attacks on those steps would show nothing.
async function startedAgain() {
  const { verification, code } = await codeSent();
  await attempt(verification, code);
  const start = (device, more = {}) => call("POST", "/applications", {
    key: randomUUID(), json: { phoneVerificationId: verification, deviceKey: device.deviceKey, ...more } });
  judge("take-over", "an application of a verified number (a control)", [200, 201], await start(new Phone()));
  judge("take-over", "another device that replaces the application with the used verification", REFUSED,
    await start(new Phone(), { replaceOpenApplication: true }));
}

async function skippedSteps({ own, phone, answerWith, challenge }, attacker) {
  judge("take-over", "a challenge of one application at another", REFUSED,
    await answerWith(attacker.path, await challenge(own), phone));
  const { token } = parsed(await answerWith(own, await challenge(own), phone));
  const post = (path, body, more = {}) => call("POST", own + path, { token, key: randomUUID(), json: body, ...more });
  const upload = (kind, raw, type) =>
    call("PUT", `${own}/files/${randomUUID()}?kind=${kind}`, { token, raw, type });
  const face = image("KBI-FACE");
  // Of the size of a photo, so that the refusal comes while the app still sends.
  judge("skipped step", "an identity image before consent", [403], await upload("ID_FRONT",
    Buffer.concat([face, Buffer.alloc(5 * 1024 * 1024)]), "image/png"));
  judge("skipped step", "a submission of an empty application", REFUSED, await post("/submissions"));
  const terms = parsed(await call("GET", `${own}/terms`, { token }));
  judge("skipped step", "terms accepted before an approval", REFUSED,
    await post("/terms-acceptances", { version: terms.version, digest: terms.digest }));

  const { texts } = parsed(await call("GET", "/consent-texts"));
  judge("extra fields", "a status in a consent", REFUSED, await post("/consents", {
    purpose: texts[0].purpose, textVersion: texts[0].version, status: "COMPLETED" }));
  judge("extra fields", "a consent to a text that does not exist", REFUSED,
    await post("/consents", { purpose: texts[0].purpose, textVersion: "never-shown" }));
  for (const { purpose, version } of texts) await post("/consents", { purpose, textVersion: version });
  for (const field of ["status", "riskScore", "identityNumber", "applicationId", "__proto__"]) {
    judge("extra fields", `customer data with the field ${field}`, REFUSED,
      await post("/data", { values: JSON.parse(`{"${field}":"1"}`) }));
  }

  judge("odd input", "customer data that is right (a control)", [200], await post("/data", { values: { occupation: "Tester" } }));

  // Either answer is right for odd text; a server error is not.
  const handled = [200, ...REFUSED];
  for (const [name, text] of Object.entries({
    "SQL": "'; drop table customer_data; --",
    "a script": "<script>alert(1)</script>",
    "an expression": "${7*7}#{7*7}[[${7*7}]]",
    "a NUL character": "a\u0000b",
    "half a surrogate pair": "a\ud800b",
    "line ends": "a\r\nSet-Cookie: x=y",
    "a text direction change": "a\u202eb",
  })) {
    judge("odd input", `customer data with ${name}`, handled, await post("/data", { values: { occupation: text } }));
  }
  const malformed = {
    "100,000 open brackets": Buffer.from("[".repeat(100_000)),
    "bytes that are no UTF-8": Buffer.from([0x7b, 0x22, 0xff, 0xfe, 0x22, 0x3a, 0x31, 0x7d]),
    "a number of 100,000 digits": Buffer.from(`{"values":${"9".repeat(100_000)}}`),
    "a polymorphic type": Buffer.from('{"@class":"java.lang.ProcessBuilder","values":{"occupation":"x"}}'),
    "one megabyte of text": Buffer.from(JSON.stringify({ values: { occupation: "x".repeat(1_000_000) } })),
  };
  for (const [name, raw] of Object.entries(malformed)) {
    judge("odd input", `a body with ${name}`, REFUSED,
      await post("/data", undefined, { raw, type: "application/json" }));
  }
  judge("odd input", "XML with an external entity", REFUSED, await post("/data", undefined, {
    raw: Buffer.from('<!DOCTYPE a [<!ENTITY b SYSTEM "file:///etc/passwd">]><a>&b;</a>'), type: "application/xml" }));
  judge("odd input", "a form in place of JSON", REFUSED, await post("/data", undefined, {
    raw: Buffer.from("values=1"), type: "application/x-www-form-urlencoded" }));

  judge("upload", "a page as an image", REFUSED, await upload("ID_FRONT", Buffer.from("<html></html>"), "image/png"));
  judge("upload", "a drawing with a script", REFUSED,
    await upload("ID_FRONT", Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" onload="alert(1)"/>'), "image/svg+xml"));
  judge("upload", "signed terms from the customer", REFUSED, await upload("SIGNED_TERMS", face, "image/png"));
  judge("upload", "a kind that is a path", REFUSED, await upload("../../etc", face, "image/png"));
  judge("upload", "a file above 10 MB", [413, 400], await upload("ID_FRONT",
    Buffer.concat([face, Buffer.alloc(10 * 1024 * 1024)]), "image/png"));
  const file = randomUUID();
  const put = (path, used, raw) =>
    call("PUT", `${path}/files/${file}?kind=ID_FRONT`, { token: used, raw, type: "image/png" });
  judge("upload", "the first file under an ID (a control: it is taken)", [200], await put(own, token, face));
  judge("upload", "another file under the ID of a stored one", [409], await put(own, token, image("KBI-OTHER")));
  judge("object access", "the file ID of another customer", REFUSED, await put(attacker.path, attacker.token, face));

  const key = randomUUID();
  judge("business rule", "one idempotency key for two different requests: the first (a control)", [200],
    await post("/data", { values: { occupation: "One" } }, { key }));
  judge("business rule", "one idempotency key for two different requests: the second", [409],
    await post("/data", { values: { occupation: "Two" } }, { key }));
  // A step that is refused because the application has ended says nothing about the attack.
  const after = parsed(await call("GET", own, { token }));
  claim("skipped step", "the application of these attacks is still a draft (a control)", after.status === "DRAFT",
    [after.status]);
}

async function theApi() {
  judge("browser", "an answer that another origin could read", [200, 403],
    await call("GET", "/consent-texts", { headers: { origin: "https://evil.example" } }));
  // A preflight permits something only through its Access-Control headers, which the verdict looks for.
  judge("browser", "a preflight of another origin", [200, 204, ...REFUSED], await call("OPTIONS", "/applications", {
    headers: { origin: "https://evil.example", "access-control-request-method": "POST" } }));
  judge("method", "TRACE", REFUSED, await call("TRACE", "/consent-texts"));
  judge("method", "DELETE of a step that only reads", REFUSED, await call("DELETE", "/consent-texts"));
}

/** The limits per address, with every header that could name another address. */
async function limits() {
  const named = (count) => {
    const address = `203.0.113.${count % 250}`;
    return { "x-forwarded-for": address, forwarded: `for=${address}`, "x-real-ip": address, "true-client-ip": address,
      "x-client-ip": address, "cf-connecting-ip": address };
  };
  const requests = [];
  for (let count = 1; count <= 101; count++) {
    requests.push(await call("GET", "/consent-texts", { from: ADDRESSES[0], headers: named(count) }));
  }
  judge("rate limit", "the 101st request of an address that names others", [429], requests[100]);
  claim("rate limit", "the first 100 requests are answered (a control)",
    requests.slice(0, 100).every((answer) => answer.status === 200), [requests.filter((a) => a.status === 200).length]);

  // The same operation in other spellings must count as the same.
  const spellings = ["/phone-verifications", "/phone%2Dverifications", "/phone-verifications/", "/%70hone-verifications"];
  const codes = [];
  for (let count = 1; count <= 14; count++) {
    codes.push(await call("POST", spellings[count % spellings.length], {
      from: ADDRESSES[1], headers: named(count), json: { phoneNumber: phoneNumber() } }));
  }
  const sent = codes.filter((answer) => answer.status === 201).length;
  claim("rate limit", "at most 10 codes for one address, however the path is spelled", sent <= 10 && sent > 0, [sent]);
}

/** Whether a connection opens: from the network of the gateway none to the core may. */
const opens = (host, port) => new Promise((resolve) => {
  const socket = createConnection({ host, port, timeout: 3000 });
  const end = (answer) => { socket.destroy(); resolve(answer); };
  socket.on("connect", () => end(true)).on("timeout", () => end(false)).on("error", () => end(false));
});

async function network() {
  claim("network", "the gateway can be reached (a control)", await opens("gateway", 8080), []);
  for (const [name, { address, port }] of Object.entries(INSIDE)) {
    const reached = (await opens(name, port)) || (await opens(address, port));
    claim("network", `${name} cannot be reached from the gateway's network`, !reached, []);
  }
}

const honest = app({ from: ADDRESSES[2], minutes: 15 });
const hostile = app({ from: ADDRESSES[3], minutes: 15 });
try {
  await honest.start();
  await hostile.start();
  const victim = await honest.held();
  const before = JSON.stringify(await honest.status());
  const attacker = await hostile.held();
  PROGRESS("two customers have started; one attacks the other");
  await network();
  await otherCustomers(victim, attacker);
  await forgedTokens(victim, attacker);
  await oneTimePasswords();
  await skippedSteps(await takeOver(), attacker);
  await startedAgain();
  await theApi();
  await limits();
  claim("object access", "the attacked application is unchanged", before === JSON.stringify(await honest.status()), []);
  await honest.finish();
  claim("object access", "the attacked customer still reaches an open account", true, []);
} catch (failed) {
  // An attack that could not be tried is not one that was withstood.
  record("run", "every attack was tried", { got: [], why: failed.message });
}
console.log(`ATTACK-RESULT ${JSON.stringify({ held, broken })}`);
