// A customer replaces a lost phone, and an attacker tries to (PRD-005 AC-001 to AC-003, AC-006,
// AC-008 to AC-010, AC-013, AC-020): the same app on an old and on a new phone.
import { randomUUID } from "node:crypto";
import { setTimeout as sleep } from "node:timers/promises";
import { app, messages } from "./app.mjs";
import { image, person, recoveryCaptures } from "./captures.mjs";
import { answer, recover, signIn } from "./replacement.mjs";

// Prints steps and statuses only: never a code, a token or a value of the person (PRD-004 NFR-004).
const say = (text) => console.log(`test-client: ${text}`);

function expect(what, actual, wanted) {
  if (actual !== wanted) throw new Error(`${what}: ${actual}, expected ${wanted}`);
  say(`${what}: ${actual}`);
}

/** The status with which a call is refused, or 200. */
const refusal = (call) => call.then(() => 200, (failed) => {
  if (!failed.status) throw failed;
  return failed.status;
});

/** What arrives at an address within a minute; the services send after the step has been answered. */
async function arrives(address) {
  const until = Date.now() + 60 * 1000;
  while (Date.now() < until) {
    if ((await messages(address)).length > 0) return true;
    await sleep(1000);
  }
  return false;
}

async function main() {
  const old = app({ say });
  const application = await old.start();
  await old.finish();
  const { someone } = old.customer;
  expect("the old phone signs in", await signIn(old, application), "ACCEPTED");

  // Chip data with a genuine security object and a changed value (AC-009).
  const first = await recover(old);
  expect("a token for the signature of another device", await refusal(first.signed(old.phone)), 422);
  const genuine = { someone, portrait: image("KBI-FACE") };
  const [selfie] = recoveryCaptures(someone);
  expect("a capture before the consent is stored", await refusal(first.upload(selfie)) === 200, false);
  await first.prepare();
  const token = await first.token();
  for (const [what, method, tail, options] of [
    ["the application", "GET", "", {}],
    ["its terms", "GET", "/terms", {}],
    ["a file of it", "PUT", `/files/${randomUUID()}?kind=ID_FRONT`, { type: "image/png", file: image("KBI-FACE") }],
    ["its data", "POST", "/data", { key: randomUUID(), json: { values: { occupation: "Tester" } } }],
  ]) {
    const call = old.api(method, `/applications/${application}${tail}`, { ...options, token });
    expect(`${what} with the recovery token (AC-006)`, await refusal(call), 404);
  }
  const changed = [
    ["identity number", recoveryCaptures({ ...someone, identityNumber: person().identityNumber }, { signed: genuine }), "STARTED"],
    ["name", recoveryCaptures({ ...someone, fullName: "NGUYEN VAN OTHER" }, { signed: genuine }), "STARTED"],
    ["portrait", recoveryCaptures(someone, { selfie: "", portrait: "attacker", signed: genuine }), "REJECTED"],
  ];
  for (const [value, files, wanted] of changed) {
    expect(`a chip with a changed ${value} (AC-009)`, (await first.submit(files)).status, wanted);
  }

  // The SIM card with an own genuine card, then with a matching portrait, then a reissued card (AC-010).
  const second = await recover(old);
  await second.prepare();
  expect("the own card of an attacker (AC-010)",
    (await second.submit(recoveryCaptures(person(), { selfie: "attacker" }))).status, "STARTED");
  expect("a face that matches the portrait only (AC-010)",
    (await second.submit(recoveryCaptures(someone, { selfie: "attacker" }))).status, "STARTED");
  const reissued = { ...someone, documentNumber: person().documentNumber };
  expect("a reissued card (AC-010)", (await second.submit(recoveryCaptures(reissued))).status, "WAITING");
  expect("the old phone signs in during the wait", await signIn(old, application), "REFUSED");
  expect("the new phone signs in during the wait", await signIn(second.next, application), "REFUSED");
  await answer(old, application, "OBJECT", "recovery-objections");
  expect("after an objection of the old phone (AC-014)", (await second.status()).status, "IN_REVIEW");
  expect("after the cancellation", (await second.cancel()).status, "CANCELLED");
  expect("the old phone signs in again (AC-013)", await signIn(old, application), "ACCEPTED");
  expect("the cancelled new phone signs in", await signIn(second.next, application), "REFUSED");

  // The customer confirms on the old phone: the credentials are replaced without a wait (AC-002).
  const third = await recover(old);
  await third.prepare();
  expect("messages to the new phone before the replacement (AC-020)", (await messages(third.pushToken)).length, 0);
  await answer(old, application, "CONFIRM", "recovery-confirmations");
  expect("a recovery that the old phone confirmed", (await third.submit(recoveryCaptures(someone))).status, "COMPLETED");
  expect("the new phone signs in (AC-001)", await signIn(third.next, application), "ACCEPTED");
  expect("the old phone signs in", await signIn(old, application), "REFUSED");
  const { challengeId, challenge } = await old.api("POST", `/applications/${application}/challenges`);
  const oldKey = old.api("POST", `/applications/${application}/step-tokens`, {
    json: { challengeId, signature: old.phone.sign(challenge) },
  });
  expect("a step token for the old device key is given", await refusal(oldKey) === 200, false);
  expect("a push message reaches the new phone (AC-020)", await arrives(third.pushToken), true);

  // The customer suspends: the new passkey stops working too (AC-003).
  const verificationId = await third.next.verify("/recovery-verifications");
  await third.next.api("POST", "/credential-suspensions", { key: randomUUID(), json: { verificationId } });
  expect("the new phone signs in after the suspension (AC-003)", await signIn(third.next, application), "REFUSED");
  say("the recovery journey ended as required");
}

try {
  await main();
} catch (failed) {
  console.error(`test-client: failed: ${failed.message}`);
  process.exitCode = 1;
}
