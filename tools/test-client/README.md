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

Every platform setup builds its image, as `kbi-local/test-client`, because Compose needs one for each
container that mounts a platform volume. Its own tests run in that build:

```bash
docker build -t kbi-check/test-client:latest tools/test-client
```
