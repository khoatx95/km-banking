import assert from "node:assert/strict";
import { test } from "node:test";
import { measure, percentile } from "./measure.mjs";

test("a percentile is the value of the nearest rank", () => {
  const values = Array.from({ length: 100 }, (_, index) => index + 1);
  assert.equal(percentile(values, 0.95), 95);
  assert.equal(percentile(values, 0.5), 50);
  assert.equal(percentile([7], 0.99), 7);
  assert.equal(percentile([], 0.95), null);
});

test("uploads are no step requests, and only a status from 500 is a server error", () => {
  const answer = (method, route, status, took, phase = "rate") => ({ method, route, status, took, phase });
  const measured = measure([
    answer("GET", "/applications/{id}", 200, 10),
    answer("POST", "/applications", 429, 30, "arrivals"),
    answer("PUT", "/applications/{id}/files/{id}", 503, 900),
    answer("PUT", "/applications/{id}/push-target", 204, 20),
  ]);
  assert.equal(measured.total, 4);
  assert.equal(measured.serverErrors, 1);
  assert.equal(measured.steps.count, 3);
  assert.equal(measured.stepsAtRate.count, 2);
  assert.equal(measured.stepsAtRate.p95, 20);
  assert.equal(measured.uploads.p95, 900);
});
