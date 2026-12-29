# Provider simulator

Simulated providers for the [integration service](../../../services/integration/README.md)
(PRD-002, [DEC-024](../../../knowledge/decisions/DEC-024-integration-service-choices.md)). It is used
by the local stack and by the integration tests, and is never part of a service image. It keeps
everything in memory and logs no body. Send it synthetic data only.

## Answers

| Request | Answer |
|---|---|
| Chip verification with a document number ending `000` | Not authentic |
| Identity data for an identity number ending `000` | `DECLINED`, `not-found` |
| Watchlist search for a name containing `SANCTIONED` | One match |
| SIM owner of a number ending `0` / `9` / other | `MISMATCH` / `NOT_AVAILABLE` / `MATCH` |
| SMS to a number ending `111` | `DECLINED` |
| Push to a device token starting `unregistered` | `DECLINED` |
| Email to `refused@...` | `DECLINED` |
| Signing by a signer whose name starts `REFUSE` | Refused in the callback |

A signing is answered at once; when `SIMULATOR_CALLBACK_URL` is set, the result follows as a callback
signed with `SIMULATOR_CALLBACK_KEY`. Calls need a bearer credential listed in
`SIMULATOR_CREDENTIALS`.

## Faults

`POST /_control/faults` takes `{"path": "watchlist/search", "count": 2, "status": 503,
"retryAfter": 1, "delayMs": 0, "malformed": false}`: the next `count` requests of the path get the
fault. `GET /_control/requests` lists the requests received (identifiers and sizes, no data) and the
callbacks sent. `DELETE /_control` clears both.
