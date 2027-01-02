// How the penetration test judges an answer: whether the defence held, and what no answer may show.

/** Words that only the inside of a service knows. */
const INSIDE = [
  /\b(?:java|javax|jakarta|org|com|tools)\.(?:[a-z0-9_]+\.)+[A-Z]\w+/, // a class name
  /\bat [\w.$]+\([\w.]+:\d+\)/, // a line of a stack trace
  /\b\w+(?:Exception|Error): /,
  /\bSQLSTATE\b|\bERROR: (?:relation|syntax|invalid|duplicate)/i,
  /\bhttps?:\/\/(?:onboarding|application|identity|document|ekyc|screening|risk|review|provisioning|notification|integration|audit|bff|console)\b/,
];

/** What an answer shows of the inside, or an empty string. */
export function disclosed(text) {
  for (const pattern of INSIDE) {
    const match = pattern.exec(text);
    if (match) return match[0].slice(0, 80);
  }
  return "";
}

/**
 * Judges one attack.
 *
 * @param expected the statuses that a defence answers with
 * @param answers what came back; every one has to be expected
 * @returns the statuses and why the defence did not hold, or an empty string when it held
 */
export function verdict(expected, answers) {
  const got = answers.map((answer) => answer.status);
  const failures = [];
  if (!answers.length) failures.push("nothing was sent");
  const other = [...new Set(got.filter((status) => !expected.includes(status)))];
  if (other.length) failures.push(`answered ${other.join(", ")}`);
  for (const answer of answers) {
    const shown = disclosed(answer.text ?? "");
    if (shown) failures.push(`the answer shows ${shown}`);
    if (answer.headers?.["access-control-allow-origin"]) failures.push("another origin may read the answer");
  }
  return { got: [...new Set(got)], why: [...new Set(failures)].join("; ") };
}
