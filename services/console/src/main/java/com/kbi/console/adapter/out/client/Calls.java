package com.kbi.console.adapter.out.client;

import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * The calls to one upstream: the time limit of its client and a circuit breaker (SAD-004). No call
 * is repeated. An answer below 500 is not a failure of the upstream.
 */
public class Calls {
  private final RestClient client;
  private final CircuitBreaker breaker;

  /** Creates the calls of one upstream. */
  public Calls(RestClient client, CircuitBreaker breaker) {
    this.client = client;
    this.breaker = breaker;
  }

  /** The text of the values as a form or a query. */
  static String encoded(Map<String, String> values) {
    return values.entrySet().stream()
        .map(entry ->
            URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8)
                + "="
                + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
        .collect(Collectors.joining("&"));
  }

  /** Sends through the breaker: an error of the server or of the line counts against it. */
  Answer send(HttpMethod method, URI address, HttpHeaders headers, byte @Nullable [] body) {
    if (!breaker.tryAcquirePermission()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    long started = System.nanoTime();
    try {
      var request = client.method(method).uri(address).headers(sent -> sent.addAll(headers));
      if (body != null) {
        request.body(body);
      }
      Answer answer =
          request.exchange((sent, received) -> {
            MediaType type = received.getHeaders().getContentType();
            return new Answer(
                received.getStatusCode().value(),
                type == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : type.toString(),
                received.getBody().readAllBytes());
          });
      if (answer.status() >= 500) {
        failed(started, new IOException("status " + answer.status()));
      } else {
        breaker.onSuccess(System.nanoTime() - started, TimeUnit.NANOSECONDS);
      }
      return answer;
    } catch (RestClientException unreachable) {
      failed(started, unreachable);
      throw new RefusedException(Refusal.UNAVAILABLE, unreachable);
    }
  }

  private void failed(long started, Exception why) {
    breaker.onError(System.nanoTime() - started, TimeUnit.NANOSECONDS, why);
  }
}
