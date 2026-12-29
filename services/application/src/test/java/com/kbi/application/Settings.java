package com.kbi.application;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/** The settings of the service under test, pointing at the containers. */
final class Settings {
  static final Issuer ISSUER = new Issuer();
  static final String KEY_ONE = key('a');
  static final String KEY_TWO = key('b');
  static final String FINGERPRINT_KEY = key('f');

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
    settings.put("spring.datasource.username", "application_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "application");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("application.security.issuer", Issuer.NAME);
    settings.put("application.security.jwk-set-uri", ISSUER.keys());
    settings.put("application.encryption.keys.[1]", KEY_ONE);
    settings.put("application.encryption.active-version", "1");
    settings.put("application.encryption.fingerprint-key", FINGERPRINT_KEY);
    settings.put("application.jobs.checkpoint-interval", "1h");
    settings.put("application.jobs.erasure-cron", "-");
    settings.put("application.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }

  private static String key(char fill) {
    return Base64.getEncoder()
        .encodeToString(
            String.valueOf(fill).repeat(32).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
  }
}
