package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.bff.bootstrap.BffApplication;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** An owner with a certificate of another authority gets nothing, not even the token. */
class TrustIT {
  @Test
  @Tag("DATA-09")
  void ownerWithAnotherCertificateGetsNothing() throws IOException, InterruptedException {
    var owner = new Upstream();
    var trusted = new Upstream();
    try (var instance =
            new SpringApplicationBuilder(BffApplication.class)
                .run(
                    "--server.port=0",
                    "--bff.services.client-secret=x",
                    "--bff.services.onboarding=" + owner.url(),
                    "--bff.services.ssl-bundle=platform",
                    "--spring.ssl.bundle.pem.platform.truststore.certificate=file:"
                        + Upstream.authorities(trusted),
                    "--management.opentelemetry.tracing.export.otlp.enabled=false",
                    "--management.otlp.metrics.export.enabled=false");
        var client = HttpClient.newHttpClient()) {
      String port = instance.getEnvironment().getRequiredProperty("local.server.port");
      var request =
          HttpRequest.newBuilder(
                  URI.create("http://127.0.0.1:" + port + "/v1/applications/" + Stack.ID))
              .header("Authorization", Stack.APP_TOKEN)
              .build();

      var answer = client.send(request, HttpResponse.BodyHandlers.ofString());

      assertThat(answer.statusCode()).isEqualTo(503);
      assertThat(owner.received).isEmpty();
    }
  }
}
