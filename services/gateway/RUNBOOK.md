# gateway runbook

## Overview

`gateway` is the only way in from outside
([SAD-004](../../docs/architecture/SAD-004-onboarding-channels.md)): it passes the app to `bff` and
the staff browser to `console`, and limits what one address may send. It stores nothing.

| Part | Where |
| --- | --- |
| Containers | `kbi-local-gateway-1`, on the network `edge` only |
| Address | `https://127.0.0.1:18300` |
| Volume | `kbi-local_gateway-certs` |
| Callers | The app and staff browsers |

## Start and stop

Deliver, or deliver again, from a clean commit:

```sh
python3 scripts/deliver-local.py gateway
```

Delivery issues the certificate from the local authority and starts the service. Stop with
`docker stop kbi-local-gateway-1`; the service finishes the requests in hand within 20 seconds. A
restart clears the counters of all addresses.

## Health and diagnostics

- Readiness, on the management port inside the network:
  `docker exec kbi-local-gateway-1 /opt/java/bin/java -cp /probe HealthProbe https://127.0.0.1:8081/actuator/health/readiness /certs/ca.pem`.
- Logs: `docker logs kbi-local-gateway-1`, one ECS JSON object per line. A request line holds the
  method, the route, the status and the duration; no path, query, header, body or address.
- Metrics and SLOs: Prometheus on `https://127.0.0.1:19090`, job `kbi/gateway`
  ([slo.yaml](slo.yaml)). Traces: Jaeger on `http://127.0.0.1:16686`; the trace starts here.
- gateway metrics: `kbi.gateway.rejections` by reason (`rate`, `path`, `length`, `size`), and
  `http.server.requests` by route and status.

## Common failures

| Log message or symptom | Meaning | What to do |
| --- | --- | --- |
| `routed service app gave no answer`, requests answer 503 | `bff` or `console` did not answer in time, is down, or has a certificate of another authority | Check that container; deliver it again if its certificate changed |
| Requests answer 503 with `Retry-After: 5` and no such line | The breaker of the route is open after many failures | It tries again after 10 seconds; find why the service fails |
| Requests answer 429 | One address is over a limit | Wait the seconds of `Retry-After`. All users behind one network address share its limit |
| Uploads answer 411 or 413 | The client sent no `Content-Length`, or a file over 10 MB | Fix the client; the limit is the one of `document` |
| All requests answer 404 | The path is not under `/api/v1/` or `/console/` | Fix the address the client uses |

## Backup and restore

Nothing to back up: the service stores nothing.

## Rollback

Delivery redeploys the previous digest by itself when the new one is not healthy; the deployed and
previous digests are recorded in `deploy/local/.state/`. To go back from a healthy release, revert
the change in a commit and deliver it.

## Secrets and keys

The service holds no secret. Its certificate is issued again by every delivery from the local
authority.
