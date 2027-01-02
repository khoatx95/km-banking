import assert from "node:assert/strict";
import { test } from "node:test";
import { disclosed, verdict } from "./verdict.mjs";

test("an expected refusal holds", () => {
  const result = verdict([401, 404], [{ status: 404, text: '{"title":"Not Found","reason":"NOT_FOUND"}', headers: {} }]);
  assert.deepEqual(result, { got: [404], why: "" });
});

test("one unexpected answer of several is enough to fail", () => {
  const result = verdict([404], [{ status: 404 }, { status: 200 }, { status: 404 }]);
  assert.deepEqual(result.got, [404, 200]);
  assert.match(result.why, /answered 200/);
});

test("an attack that sent nothing did not hold", () => {
  assert.match(verdict([404], []).why, /nothing was sent/);
});

test("a refusal that shows the inside does not hold", () => {
  for (const text of [
    "org.postgresql.util.PSQLException: ERROR: relation does not exist",
    "at com.kbi.bff.adapter.in.web.Steps.post(Steps.java:41)",
    "I/O error on GET request for https://onboarding:8080/v1",
  ]) {
    assert.notEqual(disclosed(text), "", text);
    assert.match(verdict([400], [{ status: 400, text }]).why, /shows/);
  }
  assert.equal(disclosed("The path or query cannot be read."), "");
});

test("a header that opens the answer to another origin does not hold", () => {
  assert.match(verdict([200], [{ status: 200, headers: { "access-control-allow-origin": "*" } }]).why, /origin/);
});
