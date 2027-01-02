// What the answers of a load test say, without judging them (PRD-004 NFR-001, NFR-002).

/** The value below which the share of the sorted values lies, by the nearest rank. */
export function percentile(sorted, share) {
  if (!sorted.length) return null;
  return Math.round(sorted[Math.max(0, Math.ceil(share * sorted.length) - 1)]);
}

const times = (answers) => {
  const sorted = answers.map((answer) => answer.took).sort((one, other) => one - other);
  return { count: sorted.length, p50: percentile(sorted, 0.5), p95: percentile(sorted, 0.95), p99: percentile(sorted, 0.99) };
};

/**
 * How many status requests are due after `elapsed` milliseconds, when the load rises evenly from
 * nothing to `rate` requests a second over `rise` milliseconds and then stays there (DEC-040).
 */
export function dueBy(elapsed, rate, rise) {
  if (elapsed < rise) return Math.floor((rate * elapsed * elapsed) / (2000 * rise));
  return Math.floor((rate * (elapsed - rise / 2)) / 1000);
}

/** A step request is every request but a file upload (NFR-001). */
const isStep = (answer) => !(answer.method === "PUT" && answer.route.includes("/files/"));

/** An operation of a recovery (PRD-005 NFR-001, NFR-008). */
const ofRecovery = (answer) => answer.route.startsWith("/recover") || answer.route.includes("/recovery-");

export function measure(answers) {
  const statuses = {};
  for (const answer of answers) statuses[answer.status] = (statuses[answer.status] ?? 0) + 1;
  return {
    total: answers.length,
    serverErrors: answers.filter((answer) => answer.status >= 500).length,
    statuses,
    // While the status requests run at their rate, and over the whole test.
    stepsAtRate: times(answers.filter((answer) => answer.phase === "rate" && isStep(answer))),
    steps: times(answers.filter(isStep)),
    uploads: times(answers.filter((answer) => !isStep(answer))),
    recoverySteps: times(answers.filter((answer) => ofRecovery(answer) && isStep(answer))),
    recoveryRequests: answers.filter(ofRecovery).length,
    recoveryServerErrors: answers.filter((answer) => ofRecovery(answer) && answer.status >= 500).length,
  };
}
