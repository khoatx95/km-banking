import assert from "node:assert/strict";
import { test } from "node:test";
import { dueBy, measure, percentile } from "./measure.mjs";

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

test("the load rises evenly from nothing and then keeps its rate", () => {
  const due = (seconds) => dueBy(seconds * 1000, 50, 60_000);
  assert.equal(due(0), 0);
  assert.equal(due(30), 375);
  assert.equal(due(60), 1500);
  assert.equal(due(61), 1550);
  assert.equal(due(660), 31_500);
  assert.equal(dueBy(2000, 50, 0), 100);
});

test("the operations of a recovery are counted on their own", () => {
  const answer = (method, route, status, took) => ({ method, route, status, took, phase: "arrivals" });
  const measured = measure([
    answer("POST", "/recovery-verifications", 201, 10),
    answer("POST", "/applications/{id}/recovery-confirmations", 503, 40),
    answer("PUT", "/recoveries/{id}/files/{id}", 200, 900),
    answer("GET", "/applications/{id}", 500, 20),
  ]);
  assert.equal(measured.recoveryRequests, 3);
  assert.equal(measured.recoveryServerErrors, 1);
  assert.equal(measured.recoverySteps.count, 2);
  assert.equal(measured.recoverySteps.p95, 40);
});
