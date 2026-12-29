# Image of the audit service (DEC-013 K24 Q1, K34 Q1). Built from the repository root.
FROM maven:3.9-eclipse-temurin-21-noble@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 AS build
WORKDIR /src
COPY config/maven config/maven
COPY deploy/container deploy/container
COPY services/audit services/audit
WORKDIR /src/services/audit
# Tests run in the repository checks, not in the image build.
RUN mvn --batch-mode --no-transfer-progress -Dmaven.test.skip=true package
RUN javac -d /out/probe /src/deploy/container/HealthProbe.java
RUN jlink --add-modules java.base,java.compiler,java.desktop,java.instrument,java.management,java.naming,java.net.http,java.prefs,java.scripting,java.security.jgss,java.security.sasl,java.sql,jdk.crypto.ec,jdk.jfr,jdk.management,jdk.naming.dns,jdk.security.auth,jdk.unsupported \
    --strip-debug --no-header-files --no-man-pages --compress zip-6 --output /out/java
RUN java -Djarmode=tools -jar target/audit.jar extract --destination /out/app \
    && install -D -m 0444 target/classes/META-INF/sbom/application.cdx.json /out/app/META-INF/sbom/application.cdx.json \
    && mkdir -p /out/data/signatures

FROM gcr.io/distroless/cc-debian13:nonroot@sha256:147226966a55b5d45e282d5c504872f2b0abcc2ef2a3a7eba44f8e175f872bdd
COPY --from=build /out/java /opt/java
COPY --from=build /out/probe /probe
COPY --from=build /out/app /app
# A new volume takes this owner, so that the service can create the day's signature.
COPY --from=build --chown=65532:65532 /out/data /var/lib/audit
USER nonroot
ENTRYPOINT ["/opt/java/bin/java", "-XX:MaxRAMPercentage=70", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/audit.jar"]
