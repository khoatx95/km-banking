package com.kbi.identity;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/** The settings of the service under test, pointing at the containers and the stubs. */
final class Settings {
  static final Issuer ISSUER = new Issuer();
  static final Others OTHERS = new Others();
  static final String RP_ID = "localhost";
  static final String ORIGIN = "https://localhost";
  private static final String HASH_KEY = randomKey();
  private static final String COLUMN_KEY = randomKey();
  static final KeyPair STEP_KEY = ecKey();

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
    settings.put("spring.datasource.username", "identity_app");
    settings.put("spring.datasource.password", "app-password");
    settings.put("spring.flyway.user", "identity");
    settings.put("spring.flyway.password", "owner-password");
    settings.put("spring.kafka.bootstrap-servers", Containers.KAFKA.getBootstrapServers());
    settings.put("identity.security.issuer", Issuer.NAME);
    settings.put("identity.security.jwk-set-uri", ISSUER.keys());
    settings.put("identity.services.token-uri", OTHERS.url() + "/token");
    settings.put("identity.services.client-secret", "secret");
    settings.put("identity.services.application", OTHERS.url());
    settings.put("identity.services.integration", OTHERS.url());
    settings.put("identity.keys.hash", HASH_KEY);
    settings.put("identity.keys.column.[1]", COLUMN_KEY);
    var encoder = Base64.getEncoder();
    settings.put(
        "identity.keys.step-private", encoder.encodeToString(STEP_KEY.getPrivate().getEncoded()));
    settings.put(
        "identity.keys.step-public", encoder.encodeToString(STEP_KEY.getPublic().getEncoded()));
    settings.put("identity.sms.send-delay", "100ms");
    settings.put("identity.jobs.checkpoint-interval", "1h");
    settings.put("identity.features.recovery-enabled", "true");
    settings.put("identity.jobs.due-interval", "200ms");
    settings.put("identity.jobs.owner-check-interval", "200ms");
    settings.put("identity.jobs.erasure-cron", "-");
    settings.put("identity.jobs.cleanup-cron", "-");
    settings.put("management.otlp.metrics.export.enabled", "false");
    settings.put("management.opentelemetry.tracing.export.otlp.enabled", "false");
    return settings;
  }

  static String randomKey() {
    byte[] bytes = new byte[32];
    new SecureRandom().nextBytes(bytes);
    return Base64.getEncoder().encodeToString(bytes);
  }

  static KeyPair ecKey() {
    try {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
      generator.initialize(new ECGenParameterSpec("secp256r1"));
      return generator.generateKeyPair();
    } catch (GeneralSecurityException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
