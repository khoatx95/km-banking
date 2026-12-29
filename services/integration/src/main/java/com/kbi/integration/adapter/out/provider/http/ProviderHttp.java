package com.kbi.integration.adapter.out.provider.http;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Failure;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.ProviderFailureException;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * The connection of one adapter to its provider: its own connection pool and credentials. No body
 * is logged, and no text of the provider leaves this class.
 */
public class ProviderHttp {
  private static final Logger LOG = LoggerFactory.getLogger(ProviderHttp.class);

  private final HttpClient client;
  private final URI base;
  private final Credentials credentials;
  private final JsonMapper json;
  private final ProviderAnswers answers;
  private final Runnable nextCredentialUsed;

  /**
   * Creates the connection.
   *
   * @param client the adapter's own client, which checks the provider's certificate
   * @param base the address of the provider's operations of this adapter
   * @param nextCredentialUsed called when the current credential was refused
   */
  public ProviderHttp(
      HttpClient client,
      URI base,
      Credentials credentials,
      JsonMapper json,
      Runnable nextCredentialUsed) {
    this.client = client;
    this.base = base;
    this.credentials = credentials;
    this.json = json;
    this.answers = new ProviderAnswers(json);
    this.nextCredentialUsed = nextCredentialUsed;
  }

  /**
   * Sends the request of an operation.
   *
   * @param data only the fields on the operation's allow-list, or null
   * @param type the type of the result; {@link Void} when there is none
   */
  public <T> Answer<T> post(String path, ProviderCall call, @Nullable Object data, Class<T> type) {
    Map<String, Object> body =
        data == null
            ? Map.of(
                "operationId", call.operationId(),
                "applicationId", call.applicationId(),
                "reference", call.reference())
            : Map.of(
                "operationId", call.operationId(),
                "applicationId", call.applicationId(),
                "reference", call.reference(),
                "data", data);
    byte[] sent = json.writeValueAsBytes(body);
    return send(
        path, type, "application/json", () -> HttpRequest.BodyPublishers.ofByteArray(sent), call);
  }

  /**
   * Sends images as they are read, without holding one as a whole.
   *
   * @param images each part name with the stream of its image; opened once for each request
   */
  public <T> Answer<T> postImages(
      String path, ProviderCall call, Map<String, Supplier<InputStream>> images, Class<T> type) {
    String boundary = "image-" + UUID.randomUUID();
    return send(
        path,
        type,
        "multipart/form-data; boundary=" + boundary,
        () -> HttpRequest.BodyPublishers.ofInputStream(() -> ImageParts.of(boundary, images)),
        call);
  }

  private <T> Answer<T> send(
      String path,
      Class<T> type,
      String contentType,
      Supplier<HttpRequest.BodyPublisher> body,
      ProviderCall call) {
    HttpResponse<byte[]> response =
        exchange(path, contentType, body.get(), credentials.current(), call);
    String next = credentials.next();
    // A refused request had no effect, so it may be sent again, also when it is not repeatable.
    if (response.statusCode() == 401 && next != null && !next.isBlank()) {
      nextCredentialUsed.run();
      response = exchange(path, contentType, body.get(), next, call);
    }
    LOG.info(
        "provider answered operation {} with status {}", call.operationId(), response.statusCode());
    return answers.read(response, type);
  }

  private HttpResponse<byte[]> exchange(
      String path,
      String contentType,
      HttpRequest.BodyPublisher body,
      String credential,
      ProviderCall call) {
    var request =
        HttpRequest.newBuilder(base.resolve(base.getPath() + "/" + path))
            .header("Content-Type", contentType)
            .header("Authorization", "Bearer " + credential)
            .header("X-Operation-Id", call.operationId().toString())
            .header("X-Application-Id", call.applicationId().toString())
            .header("X-Message-Reference", call.reference())
            .POST(body)
            .build();
    return transmit(request);
  }

  private HttpResponse<byte[]> transmit(HttpRequest request) {
    try {
      return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
    } catch (ConnectException | HttpConnectTimeoutException refused) {
      throw new ProviderFailureException(Failure.NOT_CONNECTED, refused);
    } catch (HttpTimeoutException slow) {
      throw new ProviderFailureException(Failure.TIMEOUT, slow);
    } catch (IOException lost) {
      throw new ProviderFailureException(reason(lost), lost);
    } catch (InterruptedException stopped) {
      Thread.currentThread().interrupt();
      throw new ProviderFailureException(Failure.TIMEOUT, stopped);
    }
  }

  private static Failure reason(IOException lost) {
    // A refusal while the images were read is not the provider's.
    return lost.getCause() instanceof ProviderFailureException source
        ? source.failure()
        : Failure.CONNECTION_LOST;
  }
}
