package com.kbi.provisioning;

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
    settings.put("spring.datasource.username", "provisioning_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "provisioning");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("provisioning.security.issuer", Issuer.NAME);
    settings.put("provisioning.security.jwk-set-uri", ISSUER.keys());
    settings.put("provisioning.services.token-uri", OTHERS.url() + "/token");
    settings.put("provisioning.services.client-secret", "secret");
    settings.put("provisioning.services.application", OTHERS.url());
    settings.put("provisioning.services.integration", OTHERS.url());
    settings.put("provisioning.jobs.checkpoint-interval", "1h");
    settings.put("provisioning.jobs.erasure-cron", "-");
    settings.put("provisioning.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }
}
