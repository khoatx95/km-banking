package com.kbi.integration;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The settings of the service under test, pointing at the containers and the simulator. */
final class Settings {
  static final Issuer ISSUER = new Issuer();
  static final DocumentService DOCUMENTS = new DocumentService();
  static final String CALLBACK_KEY = "callback-key-for-tests-0000000001";
  static final String NEXT_CALLBACK_KEY = "callback-key-for-tests-0000000002";
  static final List<String> ADAPTERS =
      List.of(
          "national-id",
          "ekyc-vendor",
          "watchlist",
          "telco",
          "core-banking",
          "e-signature",
          "push",
          "email");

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
    settings.put("spring.datasource.username", "integration_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "integration");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("integration.security.issuer", Issuer.NAME);
    settings.put("integration.security.jwk-set-uri", ISSUER.keys());
    for (String adapter : ADAPTERS) {
      settings.put("integration.features." + adapter + "-enabled", "true");
      String prefix = "integration.adapters." + adapter;
      settings.put(prefix + ".url", Simulator.url() + "/" + adapter);
      settings.put(prefix + ".credential", Simulator.CREDENTIAL);
      settings.put(prefix + ".rate-per-second", "1000");
    }
    settings.put("integration.document.url", DOCUMENTS.url());
    settings.put("integration.document.token-url", DOCUMENTS.url() + "/token");
    settings.put("integration.document.client-secret", "s3cret");
    settings.put("integration.callback.current-key", CALLBACK_KEY);
    settings.put("integration.callback.next-key", NEXT_CALLBACK_KEY);
    settings.put("integration.callback.rate-per-second", "1000");
    // Faults of one test must not open a breaker for the others; FailureIT tests the breaker.
    settings.put("integration.breaker.minimum-calls", "1000");
    settings.put("integration.jobs.checkpoint-interval", "1h");
    settings.put("integration.jobs.stale-interval", "1h");
    settings.put("integration.jobs.erasure-cron", "-");
    settings.put("integration.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }
}
