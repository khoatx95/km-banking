// The app and its phone as one client of the gateway (PRD-004 FR-019): what the journey and the load
// test share. It talks to the gateway of the local stack and to the phone side of the provider
// simulator, trusts only the local certificate authority and has no setting that changes either
// (SAD-004).
import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { request } from "node:https";
import { setTimeout as sleep } from "node:timers/promises";
import { captures, person, phoneNumber } from "./captures.mjs";
import { Phone } from "./phone.mjs";

export const GATEWAY = "https://gateway:8080";
const MESSAGES = "https://simulator-phone:8444";
const AUTHORITY = "/certs/ca.pem";
// The origin of the app, which the identity service accepts for passkeys.
export const ORIGIN = "https://localhost";
const ENDED = ["COMPLETED", "REJECTED", "EXPIRED", "CANCELLED", "FAILED"];

let authority;

/** One request, answered with whatever status comes. */
export function exchange(url, method, headers, body, from) {
  authority ??= readFileSync(AUTHORITY);
  return new Promise((resolve, reject) => {
    const options = { method, headers, ca: authority, timeout: 30_000 };
    // The address the gateway sees: the load test gives each phone its own.
    if (from) Object.assign(options, { localAddress: from, family: 4 });
    const sent = request(url, options, (answer) => {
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

/** What the phone has received by SMS or push, newest last. */
export async function messages(address) {
  const answer = await exchange(`${MESSAGES}/messages?to=${encodeURIComponent(address)}`, "GET", {});
  if (answer.status !== 200) throw new Error(`the simulator answered ${answer.status}`);
  return JSON.parse(answer.text).messages;
}

/** The route of a path, without any value of it. */
const route = (path) => path.replace(/[0-9a-f-]{36}/g, "{id}").replace(/\/messages\/[^/]+/, "/messages/{id}")
  .replace(/\?.*$/, "");

/**
 * One phone with the app on it.
 *
 * @param options.say what to print about a step; never a code, a token or a value of the person
 * @param options.from the source address of its requests, or none for the container's own
 * @param options.observe called for every answer of the gateway: route, method, status, milliseconds
 * @param options.minutes how long this phone keeps trying
 * @param options.customer the person and number of another phone of the same customer, for a new one
 */
export function app({ say = () => {}, from, observe = () => {}, minutes = 10, customer } = {}) {
  const deadline = Date.now() + minutes * 60 * 1000;
  const phone = new Phone();
  const someone = customer?.someone ?? person();
  const number = customer?.number ?? phoneNumber();
  const pushToken = `journey-${randomUUID()}`;
  const confirmed = new Set();
  let application;
  let own;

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
      const before = performance.now();
      const answer = await exchange(`${GATEWAY}/api/v1${path}`, method, headers, body, from);
      observe(route(path), method, answer.status, performance.now() - before);
      if ([429, 502, 503, 504].includes(answer.status) && Date.now() < deadline) {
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
        const refused = new Error(`${method} ${route(path)}: ${answer.status} ${reason}`);
        refused.status = answer.status;
        throw refused;
      }
      return answer.text ? JSON.parse(answer.text) : null;
    }
  }

  /** The code of the send that follows: the phone keeps every message it has received. */
  async function oneTimePassword(send) {
    const earlier = (await messages(number)).length;
    const sent = await send();
    return { ...sent, code: await received(earlier) };
  }

  async function received(earlier) {
    while (Date.now() < deadline) {
      for (const message of (await messages(number)).slice(earlier)) {
        const code = /\b[0-9]{6}\b/.exec(message.text ?? "");
        if (code) return code[0];
      }
      await sleep(500);
    }
    throw new Error("no one-time password arrived");
  }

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

  /** Confirms the number with a one-time password and returns the verification. */
  async function verify(path) {
    const { verificationId, code } = await oneTimePassword(
      () => api("POST", path, { json: { phoneNumber: number } }));
    await api("POST", `${path}/${verificationId}/attempts`, { json: { code } });
    say("the phone number is confirmed");
    return verificationId;
  }

  /** From the phone number to an application that waits for the first step. */
  async function start() {
    const verificationId = await verify("/phone-verifications");
    application = await api("POST", "/applications", {
      key: randomUUID(),
      json: { phoneVerificationId: verificationId, deviceKey: phone.deviceKey },
    });
    own = `/applications/${application.applicationId}`;
    say(`application ${application.applicationId} started`);
    return application.applicationId;
  }

  /** From a started application to the open account. */
  async function finish() {
    await step("PUT", "/push-target", { json: { deviceToken: pushToken } });
    let shown = "";
    while (Date.now() < deadline) {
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

  return {
    start,
    finish,
    /** One read of the application's status: the step request of the load test. */
    status: () => step("GET", ""),
    /** What the attacks of the penetration test need of an honest phone. */
    held: async () => ({ path: own, phone, token: await stepToken() }),
    /** What a recovery needs of a phone: its keys, its calls and whose it is. */
    api,
    verify,
    phone,
    customer: { someone, number },
  };
}
