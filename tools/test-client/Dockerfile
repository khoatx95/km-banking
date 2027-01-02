# The test client of PRD-004 (FR-019): the local stack only, never part of a service image. It has no
# third-party dependency. Its own tests run when the image is built.
FROM node:24-alpine@sha256:deb5d6677935319519001805859a80efb24b45a7e9e291f574809f3b938eba6f AS test
COPY --chown=root:root app.mjs attack.mjs captures.mjs journey.mjs load.mjs measure.mjs measure.test.mjs phone.mjs phone.test.mjs recovery.mjs replacement.mjs verdict.mjs verdict.test.mjs /app/
RUN ["node", "--test", "/app/phone.test.mjs", "/app/measure.test.mjs", "/app/verdict.test.mjs"]

FROM node:24-alpine@sha256:deb5d6677935319519001805859a80efb24b45a7e9e291f574809f3b938eba6f
COPY --from=test --chown=root:root /app/app.mjs /app/attack.mjs /app/captures.mjs /app/journey.mjs /app/load.mjs /app/measure.mjs /app/phone.mjs /app/recovery.mjs /app/replacement.mjs /app/verdict.mjs /app/
USER 65532
ENTRYPOINT ["node", "/app/journey.mjs"]
