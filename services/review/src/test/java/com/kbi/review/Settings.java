package com.kbi.review;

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
    settings.put("spring.datasource.username", "review_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "review");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("review.security.issuer", Issuer.NAME);
    settings.put("review.security.jwk-set-uri", ISSUER.keys());
    settings.put("review.services.token-uri", OTHERS.url() + "/token");
    settings.put("review.services.client-secret", "secret");
    settings.put("review.services.risk", OTHERS.url());
    settings.put("review.services.ekyc", OTHERS.url());
    settings.put("review.services.screening", OTHERS.url());
    settings.put("review.services.document", OTHERS.url());
    settings.put("review.jobs.checkpoint-interval", "1h");
    settings.put("review.jobs.lateness-interval", "1h");
    settings.put("review.jobs.erasure-cron", "-");
    settings.put("review.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }
}
