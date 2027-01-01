package com.kbi.screening.adapter.out.client;

import com.kbi.screening.domain.Refusal;
import com.kbi.screening.domain.RefusedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;

/**
 * Calls one other service: a token, a time limit and a circuit breaker (DEC-013 K7). Nothing is
 * retried here; the customer's app repeats a step with its key.
 */
public class ServiceClient {
  private final HttpClient client;
  private final URI base;
  private final ServiceTokens tokens;
  private final CircuitBreaker breaker;
  private final Duration limit;

  /**
   * Creates the client of the service at the address.
   *
   * @param client the HTTP client
   * @param base where the service is
   * @param tokens the tokens for its calls
   * @param breaker stops the calls while the service fails
   * @param limit how long one call may take
   */
  public ServiceClient(
      HttpClient client, URI base, ServiceTokens tokens, CircuitBreaker breaker, Duration limit) {
    this.client = client;
    this.base = base;
    this.tokens = tokens;
    this.breaker = breaker;
    this.limit = limit;
  }

  /**
   * Sends the request and returns the body of a success; another answer becomes the refusal listed
   * for its status, and everything else {@code UNAVAILABLE}.
   */
  String call(
      String method,
      String path,
      @Nullable String body,
      Map<String, String> headers,
      Map<Integer, Refusal> refusals) {
    HttpResponse<String> response = guarded(request(method, path, body, headers));
    int status = response.statusCode();
    if (status / 100 == 2) {
      return response.body();
    }
    throw new RefusedException(refusals.getOrDefault(status, Refusal.UNAVAILABLE));
  }

  private HttpRequest request(
      String method, String path, @Nullable String body, Map<String, String> headers) {
    var request =
        HttpRequest.newBuilder(base.resolve(path))
            .timeout(limit)
            .header("Authorization", "Bearer " + tokens.token())
            .header("Content-Type", "application/json")
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    headers.forEach(request::header);
    return request.build();
  }

  /** Sends through the breaker: an error of the server or of the line counts against it. */
  private HttpResponse<String> guarded(HttpRequest request) {
    if (!breaker.tryAcquirePermission()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    long started = System.nanoTime();
    try {
      HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() >= 500) {
        failed(started, new IOException("status " + response.statusCode()));
      } else {
        breaker.onSuccess(System.nanoTime() - started, TimeUnit.NANOSECONDS);
      }
      return response;
    } catch (IOException unreachable) {
      failed(started, unreachable);
      throw new RefusedException(Refusal.UNAVAILABLE, unreachable);
    } catch (InterruptedException stopped) {
      breaker.releasePermission();
      Thread.currentThread().interrupt();
      throw new RefusedException(Refusal.UNAVAILABLE, stopped);
    }
  }

  private void failed(long started, IOException why) {
    breaker.onError(System.nanoTime() - started, TimeUnit.NANOSECONDS, why);
  }
}
