// Plays the app and its phone from the phone number to an open account (PRD-004 FR-019, AC-001).
import { app } from "./app.mjs";

// Prints steps and statuses only: never a code, a token or a value of the person (PRD-004 NFR-004).
const say = (text) => console.log(`test-client: ${text}`);

try {
  const phone = app({ say });
  await phone.start();
  await phone.finish();
} catch (failed) {
  console.error(`test-client: failed: ${failed.message}`);
  process.exitCode = 1;
}
