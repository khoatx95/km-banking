# Simulated providers of the integration service (PRD-002, DEC-024): the local stack and tests only,
# never part of a service image.
FROM python:3.13-alpine@sha256:2dafa4c95926379dcc636436837cce19e084c7c42cf65f141e011529febca06e
COPY --chown=root:root simulator.py /app/simulator.py
USER 65532
ENTRYPOINT ["python3", "-I", "-u", "/app/simulator.py"]
