# Provider simulator

Simulated providers for the [integration service](../../../services/integration/README.md)
(PRD-002, [DEC-024](../../../knowledge/decisions/DEC-024-integration-service-choices.md)). It is used
by the local stack and by the integration tests, and is never part of a service image. It keeps
everything in memory and logs no body. Send it synthetic data only.

## Answers

| Request | Answer |
|---|---|
| Chip verification with a document number ending `000`, or a security object that is not the Base64 of `{"hashAlgorithm", "dataGroups"}` | Not authentic. Else the algorithm and hashes of the security object |
| Identity data for an identity number ending `000` | `DECLINED`, `not-found` |
| Watchlist search for a name containing `SANCTIONED` | One match |
| Face match of two images that name different faces (`KBI-FACE:<name>`) | Score 0.05; else 0.97 |
| SIM owner of a number ending `0` / `9` / other | `MISMATCH` / `NOT_AVAILABLE` / `MATCH` |
| SMS to a number ending `111` | `DECLINED` |
| Push to a device token starting `unregistered` | `DECLINED` |
| Email to `refused@...` | `DECLINED` |
| Signing by a signer whose name starts `REFUSE` | Refused in the callback |

A signing is answered at once; when `SIMULATOR_CALLBACK_URL` is set, the result follows as a callback
signed with `SIMULATOR_CALLBACK_KEY`. Calls need a bearer credential listed in
`SIMULATOR_CREDENTIALS`.

## Identity stand-in

In the test stack of onboarding alone, where no SMS code can be read, the simulator also answers the calls of the
[onboarding service](../../../services/onboarding/README.md)
([DEC-025](../../../knowledge/decisions/DEC-025-onboarding-orchestrator-choices.md)): sending a code
(`POST /v1/phone-verifications`), confirming it (any 6 digits but `000000`), reading the verified
subject, and binding a device. It sends no message and keeps no phone number. It issues no step token
and its key set (`GET /v1/keys`) is empty, so no customer step passes in the local stack. A request
needs a bearer token, which it cannot verify.

## Messages of a phone

An SMS or push message that the simulator accepts is kept, the last 5000, for the
[test client](../../../tools/test-client/README.md). With `SIMULATOR_PHONE_HOST` set, `GET
/messages?to=<phone number or device token>` on port 8444 answers them; it listens only on the address
of that name, which the local stack puts on the network `phone` that the simulator and the test client
share. No service reaches it. A synthetic image of a card that holds `KBI-OCR:` and 12 digits is read
as that identity number.

## Faults

`POST /_control/faults` takes `{"path": "watchlist/search", "count": 2, "status": 503,
"retryAfter": 1, "delayMs": 0, "malformed": false}`: the next `count` requests of the path get the
fault. `GET /_control/requests` lists the requests received (identifiers and sizes, no data) and the
callbacks sent. `DELETE /_control` clears both.
