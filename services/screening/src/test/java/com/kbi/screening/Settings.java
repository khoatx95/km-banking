package com.kbi.screening;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/** The settings of the service under test, pointing at the containers and the stubs. */
final class Settings {
  static final Issuer ISSUER = new Issuer();
  static final Others OTHERS = new Others();
  private static final String HASH_KEY = randomKey();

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
    settings.put("spring.datasource.username", "screening_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "screening");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("screening.security.issuer", Issuer.NAME);
    settings.put("screening.security.jwk-set-uri", ISSUER.keys());
    settings.put("screening.services.token-uri", OTHERS.url() + "/token");
    settings.put("screening.services.client-secret", "secret");
    settings.put("screening.services.application", OTHERS.url());
    settings.put("screening.services.integration", OTHERS.url());
    settings.put("screening.keys.hash", HASH_KEY);
    settings.put("screening.jobs.checkpoint-interval", "1h");
    settings.put("screening.jobs.erasure-cron", "-");
    settings.put("screening.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }

  static String randomKey() {
    byte[] bytes = new byte[32];
    new SecureRandom().nextBytes(bytes);
    return Base64.getEncoder().encodeToString(bytes);
  }
}
