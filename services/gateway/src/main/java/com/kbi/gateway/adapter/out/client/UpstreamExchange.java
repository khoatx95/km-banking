package com.kbi.gateway.adapter.out.client;

import com.kbi.gateway.application.model.ExchangeAttributes;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.server.mvc.handler.ProxyExchange;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.function.ServerResponse;

/**
 * The call to a routed service: with the time limit of its size, through the breaker of its route,
 * and never repeated (SAD-004 Retries and breakers).
 */
public class UpstreamExchange implements ProxyExchange {
  private static final Logger LOG = LoggerFactory.getLogger(UpstreamExchange.class);
  private static final String RETRY_AFTER_SECONDS = "5";

  private final ProxyExchange steps;
  private final ProxyExchange files;
  private final long fileBytes;
  private final Map<String, CircuitBreaker> breakers;

  /**
   * Creates the exchange.
   *
   * @param steps the call with the time limit of a step
   * @param files the call with the time limit of a file
   * @param fileBytes the length from which a body is a file
   * @param breakers the breaker of each routed service, by host and port
   */
  public UpstreamExchange(
      ProxyExchange steps,
      ProxyExchange files,
      long fileBytes,
      Map<String, CircuitBreaker> breakers) {
    this.steps = steps;
    this.files = files;
    this.fileBytes = fileBytes;
    this.breakers = Map.copyOf(breakers);
  }

  @Override
  public ServerResponse exchange(Request request) {
    URI uri = Objects.requireNonNull(request.getUri(), "uri");
    CircuitBreaker breaker = Objects.requireNonNull(breakers.get(uri.getAuthority()), "route");
    if (!breaker.tryAcquirePermission()) {
      return unavailable();
    }
    var incoming = request.getServerRequest().servletRequest();
    ProxyExchange call = incoming.getContentLengthLong() > fileBytes ? files : steps;
    long started = System.nanoTime();
    try {
      ServerResponse answer = call.exchange(request);
      long taken = System.nanoTime() - started;
      if (answer.statusCode().is5xxServerError()) {
        breaker.onError(taken, TimeUnit.NANOSECONDS, new IllegalStateException("server error"));
      } else {
        breaker.onSuccess(taken, TimeUnit.NANOSECONDS);
      }
      return answer;
    } catch (RestClientException | UncheckedIOException failed) {
      if (incoming.getAttribute(ExchangeAttributes.CLIENT_BODY_FAILED) != null) {
        // A client that stops half-way says nothing about the service.
        breaker.releasePermission();
        return problem(HttpStatus.BAD_REQUEST, "The body could not be read.");
      }
      breaker.onError(System.nanoTime() - started, TimeUnit.NANOSECONDS, failed);
      LOG.warn("routed service {} gave no answer: {}", breaker.getName(), kind(failed));
      return unavailable();
    }
  }

  private static String kind(Throwable failed) {
    Throwable cause = failed.getCause();
    return (cause == null ? failed : cause).getClass().getSimpleName();
  }

  private static ServerResponse unavailable() {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "The request could not be completed.");
  }

  private static ServerResponse problem(HttpStatus status, String detail) {
    var response = ServerResponse.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON);
    if (status == HttpStatus.SERVICE_UNAVAILABLE) {
      response.header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS);
    }
    return response.body(ProblemDetail.forStatusAndDetail(status, detail));
  }
}
