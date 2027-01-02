# Test client

Plays the app and its phone in place of the app, which is not built
([PRD-004](../../docs/prd/PRD-004-onboarding-channels.md) FR-019,
[SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md)). It goes through the
[gateway](../../services/gateway/README.md) from the phone number to `COMPLETED` (AC-001): it confirms
the one-time password, holds a device key and signs challenges, gives the consents, registers a passkey
with a software authenticator, uploads synthetic captures, submits, accepts the terms when the
application asks for it and confirms push messages.

## Limits

- **The local stack only.** The address of the gateway, the address of the phone's messages and the
  certificate authority are constants; no setting changes them.
- **Synthetic data only.** The images show no person. The chip data names a made-up person with a new
  identity number and phone number in each run.
- It prints steps and statuses, never a code, a token or a value of the person.
- It is a program of its own in the Compose profile `simulators`, never part of a service image. It has
  no third-party dependency. Nothing starts it: it runs on demand.

The [provider simulator](../../deploy/local/simulator/README.md) keeps the SMS and push messages, as a
phone receives them, and serves them on the network `phone`, which only the two share.

## Run

One journey against a throwaway stack of every service, with fresh secrets and empty databases, removed
afterwards ([scripts/test-journey.py](../../scripts/test-journey.py); it needs Docker and about 10 GB of
free memory):

```bash
python3 scripts/test-journey.py
python3 scripts/test-journey.py --terms   # with terms acceptance on
```

## Load test

The load test of PRD-004 AC-016 runs the same app many times inside a throwaway stack of every
service ([scripts/test-load.py](../../scripts/test-load.py)):

```bash
python3 scripts/test-load.py                                    # 1,000 applications in one hour
python3 scripts/test-load.py --journeys 100 --minutes 6 --rate-minutes 3   # a shorter look
```

- The generator ([load.mjs](load.mjs)) gets 150 addresses of its own on the network `edge`, so that
  each phone stays below the limits per address; no limit is raised.
- 100 applications wait and are asked for their status. The number rises evenly from nothing to 50
  times a second over the first minute
  ([DEC-040](../../knowledge/decisions/DEC-040-load-at-the-start-of-the-load-test.md)) and then stays
  there for 10 minutes (NFR-001), while the accounts are opened at a steady rate. The answers of that
  first minute are judged like all others.
- Then 1,000 waiting cases are put into the review queue, two blocklists of 50,000 numbers and 20
  hold requests are made, and staff sign in and load the console's pages (NFR-003, NFR-007).
- It exits 1 when a target is missed, or when Docker restarted a container during the run. The
  numbers go to `build/reports/load/load.json`, and they hold for the machine that ran it only. It
  needs about 12 GB of free memory and is not run by CI.

## Penetration test

Attacks a throwaway stack of every service through the gateway, as a stranger, a customer and a member of staff
would, and removes it afterwards ([scripts/test-penetration.py](../../scripts/test-penetration.py)):

```bash
python3 scripts/test-penetration.py
python3 scripts/test-penetration.py --image risk=kbi-check/risk:latest   # with images that exist already
```

- As a customer ([attack.mjs](attack.mjs)): reads and changes another customer's application, forges and
  replays tokens and challenges, guesses one-time passwords, skips steps, sends fields and files that no app
  sends, and goes past the limits per address. In the end the attacked customer must still get an account.
- From outside and as staff: TLS versions, paths of the inside, smuggled requests, false host names, the identity
  provider, stolen and ended sessions, the role of each page, forged forms, the second person of a
  decision, and script in names. Then it searches the logs for secrets and personal data.
- It exits 1 when a defence did not hold and 2 when it could not run to its end. The results go to
  `build/reports/penetration/penetration.json`. It needs as much memory as the load test, and CI does not run it.
- It repeats known attacks. It does not replace a test by people who look for new ones.

## Recorded results

Both tests ran on 2027-01-02 on the content of `main` at `5927f2e` (the same files as commit
`ff4f840`), on one machine with 4 CPUs and 16 GB of memory. The figures hold for that machine only,
not for a hosted environment, and they do not cover later changes.

Load test, 1,000 applications in 60 minutes with 57,947 requests, every target met:

| Measure | Measured | Target |
|---|---|---|
| Accounts opened | 1,000 | 1,000 |
| Status requests a second | 50 | 50 |
| Step requests at that rate, p95 | 49 ms | at most 500 ms |
| Added by `gateway` and `bff`, p95 (18,045 traces) | 20 ms | at most 50 ms |
| Share of server errors | 0 | at most 0.5% |
| Containers restarted | 0 | 0 |
| Console: case queue, p95 | 127 ms | at most 2,000 ms |
| Console: audit search of one application, p95 | 96 ms | at most 2,000 ms |
| Console: waiting legal holds, p95 | 76 ms | at most 2,000 ms |
| Console: waiting blocklist imports, p95 | 229 ms | at most 2,000 ms |

Penetration test: 266 attacks and controls, 0 not as required.

Every platform setup builds its image, as `kbi-local/test-client`, because Compose needs one for each
container that mounts a platform volume. Its own tests run in that build:

```bash
docker build -t kbi-check/test-client:latest tools/test-client
```
