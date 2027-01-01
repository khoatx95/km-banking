# DEC-040: The load at the start of the load test

## What

The load test of PRD-004 starts 50 status requests a second at once, against services that have just
started. In some runs `gateway` then answers HTTP 503 for about half a minute. Whether the test or
the services change.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2026-12-31
- Decided: 2027-01-01
- Decision maker: the repository owner (user)
- Supersedes / superseded by: none

## Why

PRD-004 AC-016 asks that the load test meets the response and error targets: step requests within
500 ms at p95 at 50 requests a second (NFR-001), `gateway` and `bff` adding at most 50 ms, and at
most 0.5% server errors in the test. NFR-002 itself counts 99.5% over 30 days.

Measured with `scripts/test-load.py` on one machine with 4 CPUs and 16 GB:

| Run | Server errors | Step p95 at 50 requests a second | Note |
|---|---|---|---|
| 1 | none | 46 ms | 6 of 1,000 accounts went to review: repeated synthetic identity numbers, since fixed |
| 2 | 798 HTTP 503 in the first minute | not recorded, stopped | `gateway` then passed its memory limit, since raised |
| 3 | none | 101 ms | 999 of 1,000 accounts: one repeated phone number, since fixed; the console's pages met NFR-003 and NFR-007 |
| 5 | 1,864 HTTP 503 (3.2%), all in the first minute | 1,932 ms, added 87 ms | 1,000 of 1,000 accounts; the container restarted before the pages were measured |

A fourth run was cut off by a restart of the machine before it wrote figures. No single run has met
every target and ended normally.

In runs 2 and 5, `gateway` could not connect to `bff` within 2 seconds, and its circuit breaker then
refused requests to `bff`. Assumption, not measured: services that have just started, each limited to
one CPU, spend their CPU on compiling and on TLS handshakes of new connections.

## Where

`tools/test-client/load.mjs`, and the services `gateway` and `bff` of the local stack. No other
environment exists.

## When

Before AC-016 counts as met. Review it when the CPU limits, the time limits of `gateway` or the hosting
environment change.

## How

### Recommendation and question

Recommendation: A. A load that rises from nothing to 50 requests a second is the usual shape of a load
test, and counting every answer, the rise included, hides nothing. Whether it is enough to avoid the
503s is untested.

Question: what should change?

| Option | What changes | Consequence |
|---|---|---|
| A (recommended). The load rises over the first minute | `load.mjs` only; every answer still counts | The test no longer shows what happens when full load meets a stack that has just started |
| B. The services take full load from their first second | For example a warm-up before `gateway` and `bff` report ready, a longer connect time limit, or more CPU; then releases | Covers the case after a deployment; which change helps is not yet known |
| C. Nothing changes | None | The load test fails in some runs, and the 503s after a start stay a known limit |

### User decision

On 2027-01-01, asked whether to go with option A, run the full load test, and fix the ZAP port and the
README at the same time, the user answered "Go ahead for all with your suggestion".

- Option A: the load rises over the first minute and every answer still counts.
- Scope: the load test of PRD-004 AC-016, `tools/test-client/load.mjs`. No target, service, limit or
  resource changes.
- The rate check counts from the end of the rise; the response times and server errors count every
  answer, the rise included.

## Trade-offs

A is small and keeps the services as they are, but leaves a freshly started stack weak under full
load. B removes that weakness at the price of code or resources whose effect has to be measured. C
costs nothing and leaves AC-016 open.

## Anti-patterns

Running the test again until it passes, leaving the rise out of the judged answers, or counting only
the failures of the app: the app repeats a 503, so a run can end with no failure and still have missed
the error target.

## Verification

After the choice: a full run of `scripts/test-load.py` that ends with every target met. For B, also a
run that starts the full load at once.

Result, 2027-01-01, on one machine with 4 CPUs and 16 GB: a full run with option A ended normally and
met every target.

| What | Measured | Target |
|---|---|---|
| Status requests a second | 50.0 | 50 |
| Step request p95 at that rate | 71 ms | 500 ms |
| Added by `gateway` and `bff`, p95 (18,449 traces) | 29 ms | 50 ms |
| Server errors | 0 of 57,987 requests | 0.5% |
| Accounts opened | 1,000 | 1,000 |
| Containers restarted | 0 | 0 |
| Console pages p95: case queue, audit search, legal holds, blocklist imports | 134, 145, 114, 237 ms | 2,000 ms |

It is one run. It shows that the targets can be met, not how often they are.
