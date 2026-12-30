package com.kbi.notification;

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
    settings.put("spring.datasource.username", "notification_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "notification");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("notification.security.keycloak.issuer", Issuer.NAME);
    settings.put("notification.security.keycloak.jwk-set-uri", ISSUER.keys());
    settings.put("notification.security.step.issuer", Issuer.STEP_NAME);
    settings.put("notification.security.step.jwk-set-uri", ISSUER.stepKeys());
    settings.put("notification.services.token-uri", OTHERS.url() + "/token");
    settings.put("notification.services.client-secret", "secret");
    settings.put("notification.services.identity", OTHERS.url());
    settings.put("notification.services.application", OTHERS.url());
    settings.put("notification.services.integration", OTHERS.url());
    // The tests run the dispatcher themselves.
    settings.put("notification.jobs.dispatch-interval", "1h");
    settings.put("notification.jobs.checkpoint-interval", "1h");
    settings.put("notification.jobs.erasure-cron", "-");
    settings.put("notification.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }
}
