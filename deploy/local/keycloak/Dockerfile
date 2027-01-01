# Keycloak with the build step done in the image, so that it starts with a read-only root file system
# (DEC-019 Q2, compose.rego).
FROM keycloak/keycloak:26.8.4@sha256:d6fa62cdbf02f731d58ecc23d26dc90d3696a7bd839d6452189ad19b454bb165 AS build
ENV KC_DB=postgres
ENV KC_HEALTH_ENABLED=true
RUN ["/opt/keycloak/bin/kc.sh", "build"]

FROM keycloak/keycloak:26.8.4@sha256:d6fa62cdbf02f731d58ecc23d26dc90d3696a7bd839d6452189ad19b454bb165
COPY --from=build /opt/keycloak/ /opt/keycloak/
USER 1000
ENTRYPOINT ["/opt/keycloak/bin/kc.sh"]
