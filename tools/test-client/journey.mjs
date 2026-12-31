// Plays the app and its phone from the phone number to an open account (PRD-004 FR-019, AC-001).
// It talks to the gateway of the local stack and to the phone side of the provider simulator, trusts
// only the local certificate authority and has no setting that changes either (SAD-004).
import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { request } from "node:https";
import { setTimeout as sleep } from "node:timers/promises";
import { captures, person, phoneNumber } from "./captures.mjs";
import { Phone } from "./phone.mjs";

const GATEWAY = "https://gateway:8080";
const MESSAGES = "https://simulator-phone:8444";
const AUTHORITY = "/certs/ca.pem";
// The origin of the app, which the identity service accepts for passkeys.
const ORIGIN = "https://localhost";
const DEADLINE = Date.now() + 10 * 60 * 1000;
const ENDED = ["COMPLETED", "REJECTED", "EXPIRED", "CANCELLED", "FAILED"];

const ca = readFileSync(AUTHORITY);

// Prints steps and statuses only: never a code, a token or a value of the person (PRD-004 NFR-004).
const say = (text) => console.log(`test-client: ${text}`);

function exchange(url, method, headers, body) {
  return new Promise((resolve, reject) => {
    const sent = request(url, { method, headers, ca, timeout: 30_000 }, (answer) => {
      const parts = [];
      answer.on("data", (part) => parts.push(part));
      answer.on("end", () => resolve({
        status: answer.statusCode,
        headers: answer.headers,
        text: Buffer.concat(parts).toString("utf8"),
      }));
      answer.on("error", reject);
    });
    sent.on("timeout", () => sent.destroy(new Error(`${method} got no answer`)));
    sent.on("error", reject);
    sent.end(body);
  });
}

/** One operation of the app API; waits and repeats when it is asked to. */
async function api(method, path, { token, json, file, type, key } = {}) {
  const headers = {};
  let body = file;
  if (json !== undefined) {
    body = Buffer.from(JSON.stringify(json), "utf8");
    headers["content-type"] = "application/json";
  }
  if (type) headers["content-type"] = type;
  if (body) headers["content-length"] = body.length;
  if (token) headers.authorization = `Bearer ${token}`;
  if (key) headers["idempotency-key"] = key;
  for (;;) {
    const answer = await exchange(`${GATEWAY}/api/v1${path}`, method, headers, body);
    if ([429, 502, 503, 504].includes(answer.status) && Date.now() < DEADLINE) {
      await sleep(1000 * Math.min(Number(answer.headers["retry-after"] ?? 2), 30));
      continue;
    }
    if (answer.status >= 300) {
      let reason = "";
      try {
        reason = JSON.parse(answer.text).reason ?? "";
      } catch {
        reason = "no problem detail";
      }
      const refused = new Error(`${method} ${path.replace(/[0-9a-f-]{36}/g, "{id}")}: ${answer.status} ${reason}`);
      refused.status = answer.status;
      throw refused;
    }
    return answer.text ? JSON.parse(answer.text) : null;
  }
}

/** What the phone has received by SMS or push, newest last. */
async function messages(address) {
  const answer = await exchange(`${MESSAGES}/messages?to=${encodeURIComponent(address)}`, "GET", {});
  if (answer.status !== 200) throw new Error(`the simulator answered ${answer.status}`);
  return JSON.parse(answer.text).messages;
}

async function oneTimePassword(number) {
  while (Date.now() < DEADLINE) {
    for (const message of await messages(number)) {
      const code = /\b[0-9]{6}\b/.exec(message.text ?? "");
      if (code) return code[0];
    }
    await sleep(500);
  }
  throw new Error("no one-time password arrived");
}

async function journey() {
  const phone = new Phone();
  const someone = person();
  const number = phoneNumber();
  const pushToken = `journey-${randomUUID()}`;
  const confirmed = new Set();

  const { verificationId } = await api("POST", "/phone-verifications", { json: { phoneNumber: number } });
  await api("POST", `/phone-verifications/${verificationId}/attempts`, {
    json: { code: await oneTimePassword(number) },
  });
  say("the phone number is confirmed");

  let application = await api("POST", "/applications", {
    key: randomUUID(),
    json: { phoneVerificationId: verificationId, deviceKey: phone.deviceKey },
  });
  const own = `/applications/${application.applicationId}`;
  say(`application ${application.applicationId} started`);

  let held = { token: null, until: 0 };
  async function stepToken() {
    if (held.until - Date.now() > 30_000) return held.token;
    const { challengeId, challenge } = await api("POST", `${own}/challenges`);
    const answer = await api("POST", `${own}/step-tokens`, {
      json: { challengeId, signature: phone.sign(challenge) },
    });
    held = { token: answer.token, until: Date.parse(answer.expiresAt) };
    return held.token;
  }
  const step = async (method, path, options = {}) =>
    api(method, `${own}${path}`, { ...options, token: await stepToken() });
  const post = (path, json) => step("POST", path, { json, key: randomUUID() });

  async function confirmPushMessages() {
    for (const message of await messages(pushToken)) {
      if (confirmed.has(message.reference)) continue;
      await step("POST", `/messages/${message.reference}/receipt`);
      confirmed.add(message.reference);
      say("a push message arrived and is confirmed");
    }
  }

  await step("PUT", "/push-target", { json: { deviceToken: pushToken } });

  let shown = "";
  while (Date.now() < DEADLINE) {
    const state = `${application.status}, next: ${application.nextAction}`;
    if (state !== shown) say((shown = state));
    if (ENDED.includes(application.status)) break;
    switch (application.nextAction) {
      case "GIVE_CONSENT": {
        const { texts } = await api("GET", "/consent-texts");
        for (const { purpose, version } of texts) {
          application = await post("/consents", { purpose, textVersion: version });
        }
        break;
      }
      case "REGISTER_PASSKEY": {
        const options = await step("POST", "/passkey-options");
        const made = options.publicKey ?? options;
        application = await post("/passkeys", phone.register(made.challenge, made.rp.id, ORIGIN));
        break;
      }
      case "CAPTURE_AND_SUBMIT": {
        for (const [kind, type, file] of captures(someone)) {
          await step("PUT", `/files/${randomUUID()}?kind=${kind}`, { type, file });
        }
        await post("/data", {
          values: {
            currentAddress: someone.permanentAddress,
            email: "journey@example.test",
            occupation: "Tester",
          },
        });
        application = await post("/submissions");
        break;
      }
      case "SIGN_TERMS": {
        const { version, digest } = await step("GET", "/terms");
        application = await post("/terms-acceptances", { version, digest });
        break;
      }
      default: {
        await confirmPushMessages();
        await sleep(2000);
        application = await step("GET", "");
      }
    }
  }
  if (application.status !== "COMPLETED") {
    throw new Error(`the application is ${application.status}${application.reasonCode ? ` (${application.reasonCode})` : ""}`);
  }
  await confirmPushMessages();
  say("the account is open");
}

try {
  await journey();
} catch (failed) {
  console.error(`test-client: failed: ${failed.message}`);
  process.exitCode = 1;
}
