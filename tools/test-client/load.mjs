// The load test of PRD-004 AC-016: applications arrive at a steady rate from many phones, each with an
// address of its own, while further phones ask for their status at a fixed number of requests a
// second (NFR-001). It runs inside the throwaway test stack only (SAD-004); scripts/test-load.py
// starts it, gives its container the addresses and judges what it prints.
import { setTimeout as sleep } from "node:timers/promises";
import { app } from "./app.mjs";
import { measure } from "./measure.mjs";

const setting = (name, fallback) => Number(process.env[name] ?? fallback);
const addresses = (process.env.LOAD_ADDRESSES ?? "").split(",").filter(Boolean);
const journeys = setting("LOAD_JOURNEYS", 1000);
const minutes = setting("LOAD_MINUTES", 60);
const waiting = setting("LOAD_WAITING", 100);
const rate = setting("LOAD_RATE", 50);
const rateMinutes = setting("LOAD_RATE_MINUTES", 10);

const say = (text) => console.log(`load: ${text}`);
const answers = [];
const opened = [];
const failures = new Map();
let phase = "warm-up";

const observe = (route, method, status, took) => answers.push({ route, method, status, took, phase });
const failed = (error) => {
  // The message holds the route and the status, never a value of a person.
  failures.set(error.message, (failures.get(error.message) ?? 0) + 1);
};
const phoneAt = (turn, options = {}) =>
  app({ from: addresses.length ? addresses[turn % addresses.length] : undefined, observe, ...options });

async function waitingApplications() {
  const pool = [];
  for (let turn = 0; turn < waiting; turn += 10) {
    await Promise.all(Array.from({ length: Math.min(10, waiting - turn) }, async (_, index) => {
      const phone = phoneAt(turn + index, { minutes: minutes + 15 });
      try {
        await phone.start();
        pool.push(phone);
      } catch (error) {
        failed(error);
      }
    }));
  }
  return pool;
}

/** Status requests at the fixed rate, sent when due whether or not earlier ones are answered. */
async function statusRequests(pool, until) {
  const open = new Set();
  const gap = 1000 / rate;
  let sent = 0;
  let held = 0;
  const started = Date.now();
  while (Date.now() < until && pool.length) {
    const due = Math.floor((Date.now() - started) / gap);
    for (; sent < due; sent++) {
      if (open.size >= 500) {
        held++;
        continue;
      }
      const one = pool[sent % pool.length].status().catch(failed).finally(() => open.delete(one));
      open.add(one);
    }
    await sleep(gap);
  }
  await Promise.all(open);
  return { sent: sent - held, held, seconds: (Math.min(Date.now(), until) - started) / 1000 };
}

async function arrivals() {
  const gap = (minutes * 60 * 1000) / journeys;
  const started = Date.now();
  const running = [];
  for (let turn = 0; turn < journeys; turn++) {
    await sleep(Math.max(0, started + turn * gap - Date.now()));
    // After the waiting applications, so that no address asks for more than 10 passwords an hour.
    const phone = phoneAt(waiting + turn);
    running.push((async () => {
      const application = await phone.start();
      await phone.finish();
      opened.push(application);
    })().catch(failed));
  }
  await Promise.all(running);
}

say(`${waiting} applications to wait, then ${journeys} in ${minutes} minutes and ${rate} status requests a second`);
const pool = await waitingApplications();
say(`${pool.length} applications wait`);
const progress = setInterval(() => say(`${opened.length} accounts open, ${answers.length} answers, ${
  [...failures.values()].reduce((sum, count) => sum + count, 0)} failures`), 60_000);
phase = "rate";
const measured = statusRequests(pool, Date.now() + Math.min(rateMinutes, minutes) * 60 * 1000)
  .then((sent) => {
    phase = "arrivals";
    return sent;
  });
const [requests] = await Promise.all([measured, arrivals()]);
clearInterval(progress);

console.log(`LOAD-RESULT ${JSON.stringify({
  addresses: addresses.length,
  journeys,
  opened: opened.length,
  applications: opened.slice(-50),
  waiting: pool.length,
  requests,
  ...measure(answers),
  failures: Object.fromEntries(failures),
})}`);
