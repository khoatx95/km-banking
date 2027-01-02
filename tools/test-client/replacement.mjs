// The new phone of a customer and what the old one answers (PRD-005): what the recovery journey and
// the load test share.
import { randomUUID } from "node:crypto";
import { setTimeout as sleep } from "node:timers/promises";
import { app, ORIGIN } from "./app.mjs";

/** Whether the passkey and the device key of a phone are accepted together. */
export async function signIn(on, application) {
  const path = `/applications/${application}`;
  try {
    const { challengeId, challenge } = await on.api("POST", `${path}/authentication-challenges`);
    const { outcome } = await on.api("POST", `${path}/authentications`, {
      json: {
        challengeId,
        signature: on.phone.sign(challenge),
        assertion: on.phone.assert(challenge, "localhost", ORIGIN),
      },
    });
    return outcome;
  } catch (failed) {
    if (failed.status >= 400 && failed.status < 500) return "REFUSED";
    throw failed;
  }
}

/** Confirms or objects with the old phone. */
export async function answer(old, application, purpose, operation) {
  const path = `/applications/${application}`;
  const { recoveryId, challengeId, challenge } =
    await old.api("POST", `${path}/recovery-challenges`, { json: { purpose } });
  // The device key signs what the signature is for, so that it cannot serve anything else (SAD-005).
  const text = Buffer.from(`${purpose}:${recoveryId}:${challenge}`, "utf8").toString("base64url");
  await old.api("POST", `${path}/${operation}`, {
    key: randomUUID(),
    json: { challengeId, signature: old.phone.sign(text) },
  });
}

/** A new phone of the customer of the old one, with a recovery started on it. */
export async function recover(old, options = {}) {
  const next = app({ ...options, customer: old.customer });
  const verificationId = await next.verify("/recovery-verifications");
  const { recoveryId } = await next.api("POST", "/recoveries", {
    key: randomUUID(),
    json: { verificationId, deviceKey: next.phone.deviceKey },
  });
  const path = `/recoveries/${recoveryId}`;
  const pushToken = `recovery-${randomUUID()}`;
  let held = { token: null, until: 0 };
  const signed = async (by) => {
    const { challengeId, challenge } = await next.api("POST", `${path}/challenges`);
    return next.api("POST", `${path}/tokens`, { json: { challengeId, signature: by.sign(challenge) } });
  };
  const token = async () => {
    if (held.until - Date.now() > 30_000) return held.token;
    const issued = await signed(next.phone);
    held = { token: issued.token, until: Date.parse(issued.expiresAt) };
    return held.token;
  };
  const step = async (method, tail, options = {}) =>
    next.api(method, `${path}${tail}`, { ...options, token: await token() });
  const post = (tail, json) => step("POST", tail, { json, key: randomUUID() });
  const upload = async ([kind, type, file]) =>
    step("PUT", `/files/${randomUUID()}?kind=${kind}`, { type, file });

  return {
    next,
    pushToken,
    token,
    signed,
    upload,
    post,
    status: () => step("GET", "/status"),
    /** The push target, the consent and the new passkey, which come before the captures. */
    async prepare() {
      await step("PUT", "/push-target", { json: { deviceToken: pushToken } });
      const { version } = await next.api("GET", "/recovery-consent-text");
      await post("/consents", { textVersion: version });
      const options = await step("POST", "/passkey-options");
      const made = options.publicKey ?? options;
      await post("/passkeys", next.phone.register(made.challenge, made.rp.id, ORIGIN));
    },
    /** Uploads the captures, submits them and waits for the end of the checks. */
    async submit(files) {
      for (const file of files) await upload(file);
      let state = await post("/submission");
      const until = Date.now() + 2 * 60 * 1000;
      while (state.status === "CHECKING" && Date.now() < until) {
        await sleep(1000);
        state = await step("GET", "/status");
      }
      return state;
    },
    cancel: () => post("/cancellation"),
  };
}
