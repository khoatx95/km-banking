package com.kbi.ekyc;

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
    settings.put("spring.datasource.username", "ekyc_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "ekyc");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("ekyc.security.issuer", Issuer.NAME);
    settings.put("ekyc.security.jwk-set-uri", ISSUER.keys());
    settings.put("ekyc.services.token-uri", OTHERS.url() + "/token");
    settings.put("ekyc.services.client-secret", "secret");
    settings.put("ekyc.services.application", OTHERS.url());
    settings.put("ekyc.services.document", OTHERS.url());
    settings.put("ekyc.services.integration", OTHERS.url());
    settings.put("ekyc.jobs.checkpoint-interval", "1h");
    settings.put("ekyc.jobs.erasure-cron", "-");
    settings.put("ekyc.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }
}
