package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** The second email provider: an SMTP server (PRD-002 AC-001, FR-025). */
class EmailIT {
  private static final GenericContainer<?> MAIL =
      new GenericContainer<>(
              DockerImageName.parse(
                  "axllent/mailpit:v1.34.1@sha256:1c0beb8db617aa61841cfcbb166529a6c246f606059038"
                      + "e3b0bf08d609fbfb3d"))
          .withExposedPorts(1025, 8025);

  private static ConfigurableApplicationContext instance;
  private static Api api;

  @BeforeAll
  static void start() {
    MAIL.start();
    var settings = Instances.settings("integration_email");
    settings.put("integration.adapters.email.provider", "smtp");
    settings.put("spring.mail.host", MAIL.getHost());
    settings.put("spring.mail.port", Integer.toString(MAIL.getMappedPort(1025)));
    instance = Instances.start(settings);
    api = new Api(Instances.port(instance));
  }

  @AfterAll
  static void stop() {
    instance.close();
    MAIL.stop();
  }

  private static Api.Answer send(String reference) {
    return api.post(
        Stack.EMAIL.path(),
        Stack.token("notification"),
        Stack.EMAIL.body(UUID.randomUUID(), reference));
  }

  @Test
  @Tag("CONTRACT-001")
  void theMailServerReceivesTheMessageWithItsReference() throws Exception {
    var answer = send("mail-1");

    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    var request =
        HttpRequest.newBuilder(
                URI.create(
                    "http://"
                        + MAIL.getHost()
                        + ":"
                        + MAIL.getMappedPort(8025)
                        + "/api/v1/message/latest/headers"))
            .build();
    var headers =
        HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body();
    assertThat(headers).contains("mail-1").contains("a.nguyen@example.invalid");
  }

  @Test
  void serverThatIsGoneLeavesNothingUnknown() {
    var settings = Instances.settings("integration_no_mail");
    settings.put("integration.adapters.email.provider", "smtp");
    settings.put("spring.mail.host", "localhost");
    settings.put("spring.mail.port", "1");
    try (var other = Instances.start(settings)) {
      var answer =
          new Api(Instances.port(other))
              .post(
                  Stack.EMAIL.path(),
                  Stack.token("notification"),
                  Stack.EMAIL.body(UUID.randomUUID(), "mail-2"));

      assertThat(answer.status()).as(answer.body()).isEqualTo(503);
    }
  }
}
