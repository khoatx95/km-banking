package com.kbi.audit;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** The settings of the service under test, pointing at the containers. */
final class Settings {
  static final Issuer ISSUER = new Issuer();

  private Settings() {}

  static Map<String, String> of(String database, Path signatures) {
    String url =
        "jdbc:postgresql://"
            + Containers.POSTGRES.getHost()
            + ":"
            + Containers.POSTGRES.getMappedPort(5432)
            + "/"
            + database;
    Map<String, String> settings = new LinkedHashMap<>();
    settings.put("spring.datasource.url", url);
    settings.put("spring.datasource.username", "audit_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "audit");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("audit.signature-directory", signatures.toString());
    settings.put("audit.key-service.url", Containers.keyServiceUrl());
    settings.put("audit.key-service.secret-id", Containers.SECRET_ID);
    settings.put("audit.retention.password", "retention-password");
    settings.put("audit.security.issuer", Issuer.NAME);
    settings.put("audit.security.jwk-set-uri", ISSUER.keys());
    settings.put("audit.features.search-enabled", "true");
    settings.put("audit.hold-services", "application,document");
    settings.put("audit.erasure-services", "application,document");
    settings.put("audit.jobs.gap-interval", "1h");
    settings.put("audit.jobs.erasure-interval", "1h");
    settings.put("audit.jobs.sign-retry-cron", "-");
    settings.put("audit.jobs.sign-cron", "-");
    settings.put("audit.jobs.verify-cron", "-");
    settings.put("audit.jobs.retention-cron", "-");
    settings.put("audit.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }

  static Path temporaryDirectory() {
    try {
      return Files.createTempDirectory("audit-signatures");
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    }
  }
}
