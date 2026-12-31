package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.Test;

/**
 * The deployed gateway through its public port: TLS of the local authority, its two routes and the
 * shipped limits (scripts/test-deployed.py). Neither bff nor console runs in this stack.
 */
class GatewayE2E {
  private static final String PASSWORDS = "/api/v1/phone-verifications";

  @Test
  void onlyTheTwoRoutesAreServedAndPasswordsAreLimited()
      throws IOException, GeneralSecurityException, InterruptedException {
    try (var client = HttpClient.newBuilder().sslContext(trusting()).build()) {
      assertThat(get(client, "/").statusCode()).isEqualTo(404);
      assertThat(get(client, "/actuator/health/readiness").statusCode()).isEqualTo(404);
      assertThat(get(client, "/api/v1/a;b").statusCode()).isEqualTo(400);
      assertThat(get(client, "/api/v1/applications").statusCode()).isEqualTo(503);
      assertThat(get(client, "/console/cases").statusCode()).isEqualTo(503);

      for (int ask = 0; ask < 10; ask++) {
        assertThat(post(client, PASSWORDS).statusCode()).isEqualTo(503);
      }
      var refused = post(client, PASSWORDS);
      assertThat(refused.statusCode()).isEqualTo(429);
      assertThat(refused.headers().firstValue("Retry-After")).isPresent();
    }
  }

  private static HttpResponse<String> get(HttpClient client, String path)
      throws IOException, InterruptedException {
    return client.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
  }

  private static HttpResponse<String> post(HttpClient client, String path)
      throws IOException, InterruptedException {
    return client.send(
        request(path).POST(HttpRequest.BodyPublishers.ofString("{}")).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create(setting("BASE_URL") + path));
  }

  private static SSLContext trusting() throws IOException, GeneralSecurityException {
    KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
    trusted.load(null, null);
    try (InputStream pem = Files.newInputStream(Path.of(setting("CA")))) {
      trusted.setCertificateEntry(
          "authority", CertificateFactory.getInstance("X.509").generateCertificate(pem));
    }
    TrustManagerFactory managers =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    managers.init(trusted);
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(null, managers.getTrustManagers(), null);
    return context;
  }

  private static String setting(String name) {
    String value = System.getenv("GATEWAY_E2E_" + name);
    if (value == null) {
      throw new IllegalStateException("GATEWAY_E2E_" + name + " is not set");
    }
    return value;
  }
}
