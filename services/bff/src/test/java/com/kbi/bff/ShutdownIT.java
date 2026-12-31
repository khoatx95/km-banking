package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.bff.bootstrap.BffApplication;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** A step that is under way is finished before the service stops. */
class ShutdownIT extends Stack {
  @Test
  @Tag("RESOURCE-006")
  void stepUnderWayIsAnsweredWhileTheServiceStops() {
    ConfigurableApplicationContext instance = instance();
    String port = instance.getEnvironment().getRequiredProperty("local.server.port");
    ONBOARDING.delayMillis = 1000;
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/applications/" + ID))
            .header("Authorization", APP_TOKEN)
            .build();
    CompletableFuture<HttpResponse<String>> answer =
        CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString());
    await().atMost(Duration.ofSeconds(10)).until(() -> !ONBOARDING.received.isEmpty());

    instance.close();

    assertThat(answer.join().statusCode()).isEqualTo(200);
  }

  /** A second instance of its own, so that closing it leaves the shared one. */
  private static ConfigurableApplicationContext instance() {
    return new SpringApplicationBuilder(BffApplication.class)
        .run(
            "--server.port=0",
            "--bff.services.client-secret=x",
            "--bff.services.onboarding=" + ONBOARDING.url(),
            "--bff.services.ssl-bundle=platform",
            "--spring.ssl.bundle.pem.platform.truststore.certificate=file:"
                + Upstream.authorities(ONBOARDING),
            "--management.opentelemetry.tracing.export.otlp.enabled=false",
            "--management.otlp.metrics.export.enabled=false");
  }
}
