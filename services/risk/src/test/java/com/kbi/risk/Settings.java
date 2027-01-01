package com.kbi.risk;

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
    settings.put("spring.datasource.username", "risk_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "risk");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("risk.security.issuer", Issuer.NAME);
    settings.put("risk.security.jwk-set-uri", ISSUER.keys());
    settings.put("risk.services.token-uri", OTHERS.url() + "/token");
    settings.put("risk.services.client-secret", "secret");
    settings.put("risk.services.ekyc", OTHERS.url());
    settings.put("risk.services.screening", OTHERS.url());
    settings.put("risk.services.identity", OTHERS.url());
    settings.put("risk.jobs.checkpoint-interval", "1h");
    settings.put("risk.jobs.erasure-cron", "-");
    settings.put("risk.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }
}
