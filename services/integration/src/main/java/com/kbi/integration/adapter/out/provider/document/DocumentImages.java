package com.kbi.integration.adapter.out.provider.document;

import com.kbi.integration.domain.Failure;
import com.kbi.integration.domain.ProviderFailureException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Reads an image from the document service with a single-use grant (PRD-002 FR-014). */
public class DocumentImages {
  /** The largest image that the document service stores (PRD-001 FR-020). */
  private static final long LARGEST = 10L * 1024 * 1024;

  private final HttpClient client;
  private final URI base;
  private final ServiceTokens tokens;

  /** Creates the reader of the document service at the address. */
  public DocumentImages(HttpClient client, URI base, ServiceTokens tokens) {
    this.client = client;
    this.base = base;
    this.tokens = tokens;
  }

  /** The content of the granted file, as a stream. The grant cannot be used again. */
  public InputStream open(String grant) {
    var request =
        HttpRequest.newBuilder(
                base.resolve(
                    "/v1/read-grants/"
                        + URLEncoder.encode(grant, StandardCharsets.UTF_8)
                        + "/content"))
            .timeout(Duration.ofSeconds(5))
            .header("Authorization", "Bearer " + tokens.token())
            .GET()
            .build();
    try {
      HttpResponse<InputStream> response =
          client.send(request, HttpResponse.BodyHandlers.ofInputStream());
      if (response.statusCode() != 200) {
        response.body().close();
        // A used or unknown grant is the caller's fault; anything else is not reachable.
        throw new ProviderFailureException(
            response.statusCode() < 500 ? Failure.REJECTED : Failure.NOT_CONNECTED);
      }
      return limited(response.body());
    } catch (IOException unreachable) {
      throw new ProviderFailureException(Failure.NOT_CONNECTED, unreachable);
    } catch (InterruptedException stopped) {
      Thread.currentThread().interrupt();
      throw new ProviderFailureException(Failure.TIMEOUT, stopped);
    }
  }

  private static InputStream limited(InputStream body) {
    return new FilterInputStream(body) {
      private long seen;

      @Override
      public int read() throws IOException {
        int next = super.read();
        count(next < 0 ? 0 : 1);
        return next;
      }

      @Override
      public int read(byte[] target, int offset, int length) throws IOException {
        int count = super.read(target, offset, length);
        count(Math.max(0, count));
        return count;
      }

      private void count(int more) throws IOException {
        seen += more;
        if (seen > LARGEST) {
          throw new IOException(
              "the image is too large", new ProviderFailureException(Failure.REJECTED));
        }
      }
    };
  }
}
