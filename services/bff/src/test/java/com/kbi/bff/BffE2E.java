package com.kbi.bff;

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
 * The deployed bff: TLS of the local authority, its public texts and what it refuses itself
 * (scripts/test-deployed.py). No owner of a step runs in this stack; the whole journey is the test
 * client's (tools/test-client).
 */
class BffE2E {
  private static final String APPLICATION = "/v1/applications/0f0e3a52-6c77-4b57-9d8b-51a5d0b1f001";

  @Test
  void servesItsTextsAndRefusesWithoutProof()
      throws IOException, GeneralSecurityException, InterruptedException {
    try (var client = HttpClient.newBuilder().sslContext(trusting()).build()) {
      var texts = get(client, "/v1/consent-texts");
      assertThat(texts.statusCode()).isEqualTo(200);
      assertThat(texts.body()).contains("DATA_PROCESSING", "NATIONAL_ID_DATA");
      assertThat(get(client, APPLICATION).statusCode()).isEqualTo(401);
      assertThat(get(client, APPLICATION + "/terms").statusCode()).isEqualTo(401);
      var challenge =
          client.send(
              request(APPLICATION + "/challenges")
                  .POST(HttpRequest.BodyPublishers.noBody())
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(challenge.statusCode()).isEqualTo(503);
    }
  }

  private static HttpResponse<String> get(HttpClient client, String path)
      throws IOException, InterruptedException {
    return client.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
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
    String value = System.getenv("BFF_E2E_" + name);
    if (value == null) {
      throw new IllegalStateException("BFF_E2E_" + name + " is not set");
    }
    return value;
  }
}
