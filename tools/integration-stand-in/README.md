# Stand-in record of integration

Test code that the services calling a one-shot operation of `integration` share. Each stand-in of
`integration` asks [`IntegrationRecord`](java/com/kbi/standin/IntegrationRecord.java) first:
a reference that failed answers with the stored outcome, as `integration` does
([SAD-002](../../docs/architecture/SAD-002-integration-adapters.md)), so a caller that repeats the
reference instead of using a new attempt fails its test.

The one-shot operations are the POSTs that
[the contract of integration](../../services/integration/api/openapi.yaml) marks
`x-idempotency: natural-key`. A service adds the directory to its test sources with
`build-helper-maven-plugin`; `scripts/check-standards-registry.py` requires that of every service
that calls such an operation
([DEC-044](../../knowledge/decisions/DEC-044-penetration-test-regression-checks.md)).
No production code depends on it.
