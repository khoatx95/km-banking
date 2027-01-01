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
import java.time.Duration;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/**
 * Container health check for distroless images, which have no shell or curl (DEC-013 K24). Exits 0
 * when the URL answers with a 2xx status within three seconds, and 1 otherwise.
 *
 * <p>Usage: {@code java -cp /probe HealthProbe <url> [ca.pem]}. With a certificate authority, an
 * https URL is trusted only when that authority signed its certificate.
 */
public final class HealthProbe {

  private HealthProbe() {}

  /**
   * Probes the URL.
   *
   * @param args the URL to probe and, for https with a private authority, its certificate
   */
  public static void main(String[] args) {
    try {
      HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2));
      if (args.length > 1) {
        builder.sslContext(trusting(Path.of(args[1])));
      }
      HttpClient client = builder.build();
      HttpRequest request =
          HttpRequest.newBuilder(URI.create(args[0])).timeout(Duration.ofSeconds(3)).GET().build();
      int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
      System.exit(status >= 200 && status < 300 ? 0 : 1);
    } catch (Exception e) {
      System.exit(1);
    }
  }

  /** A context that trusts only the given authority. */
  private static SSLContext trusting(Path authority) throws IOException, GeneralSecurityException {
    KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
    store.load(null, null);
    try (InputStream pem = Files.newInputStream(authority)) {
      store.setCertificateEntry(
          "authority", CertificateFactory.getInstance("X.509").generateCertificate(pem));
    }
    TrustManagerFactory trust =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    trust.init(store);
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(null, trust.getTrustManagers(), null);
    return context;
  }
}
