package com.kbi.document;

import java.util.LinkedHashMap;
import java.util.Map;

/** The settings of the service under test, pointing at the containers and the stubs. */
final class Settings {
  static final Issuer ISSUER = new Issuer();
  static final Others OTHERS = new Others();

  private Settings() {}

  static Map<String, String> of(String database) {
    String url =
        "jdbc:postgresql://"
            + Containers.POSTGRES.getHost()
            + ":"
            + Containers.POSTGRES.getMappedPort(5432)
            + "/"
            + database;
    Map<String, String> settings = new LinkedHashMap<>();
    settings.put("spring.datasource.url", url);
    settings.put("spring.datasource.username", "document_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "document");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("document.security.keycloak.issuer", Issuer.NAME);
    settings.put("document.security.keycloak.jwk-set-uri", ISSUER.keys());
    settings.put("document.security.step.issuer", Issuer.STEP_NAME);
    settings.put("document.security.step.jwk-set-uri", ISSUER.stepKeys());
    settings.put("document.services.token-uri", OTHERS.url() + "/token");
    settings.put("document.services.client-secret", "secret");
    settings.put("document.services.application", OTHERS.url());
    settings.put("document.services.integration", OTHERS.url());
    settings.put("document.services.identity", OTHERS.url());
    settings.put("document.key-service.url", Containers.keyServiceUrl());
    settings.put("document.key-service.role-id", Containers.ROLE_ID);
    settings.put("document.key-service.secret-id", Containers.SECRET_ID);
    settings.put("document.store.endpoint", Containers.storeUrl());
    settings.put("document.store.access-key", Containers.ACCESS_KEY);
    settings.put("document.store.secret-key", Containers.SECRET_KEY);
    settings.put("document.jobs.checkpoint-interval", "1h");
    settings.put("document.jobs.signing-interval", "1h");
    settings.put("document.jobs.deletion-interval", "1h");
    settings.put("document.jobs.erasure-cron", "-");
    settings.put("document.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }
}
