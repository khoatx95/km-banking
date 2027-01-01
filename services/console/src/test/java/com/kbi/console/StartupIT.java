package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.console.bootstrap.ConsoleApplication;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.core.userdetails.UserDetailsService;

/** How the service starts, what stops it from starting, and how it stops. */
class StartupIT extends Stack {
  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  @Tag("START-004")
  @Tag("CFG-001")
  @Tag("CFG-004")
  void theContextStartsWithItsSettingsFromTheEnvironment() {
    try (var instance = instance("--console.sessions.idle=PT1M")) {
      assertThat(instance.isRunning()).isTrue();
      assertThat(instance.getEnvironment().getProperty("console.sessions.idle")).isEqualTo("PT1M");
      assertThat(instance.getBeanNamesForType(UserDetailsService.class)).isEmpty();
    }
    assertThat(signedIn("operator").get("/console").statusCode()).isEqualTo(200);
  }

  @Test
  @Tag("START-005")
  @Tag("CFG-002")
  @Tag("CFG-003")
  void startsNotWithoutItsSecretsOrWithKeyOfTheWrongSize() {
    assertThatThrownBy(() -> instance("--console.session-key="))
        .hasStackTraceContaining("sessionKey");
    assertThatThrownBy(() -> instance("--console.keycloak.client-secret="))
        .hasStackTraceContaining("clientSecret");
    assertThatThrownBy(() -> instance("--console.session-key=c2hvcnQ="))
        .hasStackTraceContaining("not 32 bytes");
    assertThatThrownBy(() -> instance("--console.sessions.idle=PT0S"))
        .hasStackTraceContaining("positive time");
  }

  @Test
  @Tag("DATA-09")
  void serviceWhoseCertificateNobodyHereSignedIsNotCalled() {
    var stranger = new Upstream();
    try (var instance = instance("--console.services.onboarding=" + stranger.url())) {
      String port = instance.getEnvironment().getRequiredProperty("local.server.port");
      Browser browser = signedIn("operator");

      var answer =
          send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/console/applications"))
                  .header("Cookie", browser.cookie()));

      assertThat(answer.statusCode()).isEqualTo(503);
      assertThat(stranger.received).isEmpty();
    }
  }

  @Test
  @Tag("RESOURCE-006")
  void pageUnderWayIsAnsweredWhileTheServiceStops() {
    ONBOARDING.responder = request -> Upstream.Reply.json(200, "{\"items\":[]}");
    Browser browser = signedIn("operator");
    var instance = instance();
    String port = instance.getEnvironment().getRequiredProperty("local.server.port");
    ONBOARDING.delayMillis = 1000;
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/console/applications"))
            .header("Cookie", browser.cookie())
            .build();
    CompletableFuture<HttpResponse<String>> answer =
        CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString());
    await().atMost(Duration.ofSeconds(10)).until(() -> !ONBOARDING.received.isEmpty());

    instance.close();

    assertThat(answer.join().statusCode()).isEqualTo(200);
    ONBOARDING.delayMillis = 0;
  }

  /** A second instance on the same database, with the settings of the first. */
  private static ConfigurableApplicationContext instance(String... more) {
    List<String> settings =
        new ArrayList<>(
            List.of(
                "--server.port=0",
                "--spring.datasource.url=" + Containers.POSTGRES.getJdbcUrl(),
                "--spring.datasource.password=app-password",
                "--spring.flyway.password=owner-password",
                "--console.session-key=" + KEY,
                "--console.keycloak.issuer=" + FakeKeycloak.ISSUER,
                "--console.keycloak.token-uri=" + KEYCLOAK.server.url() + "/token",
                "--console.keycloak.jwk-set-uri=" + KEYCLOAK.server.url() + "/certs",
                "--console.keycloak.client-secret=" + FakeKeycloak.SECRET,
                "--console.services.onboarding=" + ONBOARDING.url(),
                "--console.ssl-bundle=platform",
                "--spring.ssl.bundle.pem.platform.truststore.certificate=file:"
                    + Upstream.authorities(KEYCLOAK.server, ONBOARDING),
                "--management.opentelemetry.tracing.export.otlp.enabled=false",
                "--management.otlp.metrics.export.enabled=false"));
    for (String setting : more) {
      settings.removeIf(known -> known.startsWith(setting.substring(0, setting.indexOf('=') + 1)));
      settings.add(setting);
    }
    return new SpringApplicationBuilder(ConsoleApplication.class)
        .run(settings.toArray(String[]::new));
  }
}
