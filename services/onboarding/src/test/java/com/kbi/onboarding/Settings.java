package com.kbi.onboarding;

import java.util.LinkedHashMap;
import java.util.Map;

/** The settings of the service under test, pointing at the containers and the stubs. */
final class Settings {
  static final Issuer ISSUER = new Issuer();
  static final Others OTHERS = new Others();
  static final String TERMS_VERSION = "2026-01";
  static final String TERMS_DIGEST = "a".repeat(64);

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
    settings.put("spring.datasource.username", "onboarding_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "onboarding");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("onboarding.security.keycloak.issuer", Issuer.NAME);
    settings.put("onboarding.security.keycloak.jwk-set-uri", ISSUER.keys());
    settings.put("onboarding.security.step.issuer", Issuer.STEP_NAME);
    settings.put("onboarding.security.step.jwk-set-uri", ISSUER.stepKeys());
    settings.put("onboarding.services.token-uri", OTHERS.url() + "/token");
    settings.put("onboarding.services.client-secret", "secret");
    settings.put("onboarding.services.identity", OTHERS.url());
    settings.put("onboarding.services.application", OTHERS.url());
    settings.put("onboarding.terms.version", TERMS_VERSION);
    settings.put("onboarding.terms.digest", TERMS_DIGEST);
    settings.put("onboarding.features.new-applications-enabled", "true");
    settings.put("onboarding.jobs.due-interval", "1h");
    settings.put("onboarding.jobs.checkpoint-interval", "1h");
    settings.put("onboarding.jobs.erasure-cron", "-");
    settings.put("onboarding.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }
}
