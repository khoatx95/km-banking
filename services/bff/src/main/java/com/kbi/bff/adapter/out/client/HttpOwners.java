package com.kbi.bff.adapter.out.client;

import com.kbi.bff.application.model.OwnerAnswer;
import com.kbi.bff.application.model.StepRequest;
import com.kbi.bff.application.port.out.Owners;
import com.kbi.bff.domain.Owner;
import com.kbi.bff.domain.Refusal;
import com.kbi.bff.domain.RefusedException;
import com.kbi.bff.domain.Step;
import com.kbi.bff.domain.TermsReference;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls the services that own the steps, once, with a time limit and one circuit breaker for each
 * (DEC-013 K7). A refusal keeps its status; its text stays here (PRD-004 FR-009).
 */
public class HttpOwners implements Owners {
  private final Map<Owner, Upstream> upstreams;
  private final RestClient steps;
  private final RestClient files;
  private final JsonMapper json;
  private final OwnerRefusals refusals;

  /**
   * One called service.
   *
   * @param base where it is
   * @param breaker stops the calls while it fails
   * @param tokens bff's own tokens, for the owners of a step before the step token
   */
  public record Upstream(URI base, CircuitBreaker breaker, @Nullable ServiceTokens tokens) {}

  /**
   * Creates the calls.
   *
   * @param upstreams every owner
   * @param steps the client with the time limit of a step
   * @param files the client with the time limit of a file
   * @param json reads the answers that bff looks into
   */
  public HttpOwners(
      Map<Owner, Upstream> upstreams, RestClient steps, RestClient files, JsonMapper json) {
    this.upstreams = Map.copyOf(upstreams);
    this.steps = steps;
    this.files = files;
    this.json = json;
    this.refusals = new OwnerRefusals(json);
  }

  @Override
  public OwnerAnswer send(StepRequest request) {
    Step step = request.step();
    Upstream upstream = upstream(step.owner());
    String authorization =
        step.proof() == Step.Proof.CUSTOMER ? request.authorization() : ownToken(upstream);
    OwnerPaths.Call call = OwnerPaths.of(step);
    var content = request.content();
    var body = new SentBody(content.stream(), content.length());
    RestClient client = step == Step.UPLOAD || step == Step.RECOVERY_UPLOAD ? files : steps;
    var spec =
        client
            .method(call.method())
            .uri(upstream.base() + call.path(), request.ids().toArray())
            .headers(headers -> {
              set(headers, HttpHeaders.AUTHORIZATION, authorization);
              set(headers, "Idempotency-Key", request.idempotencyKey());
              set(headers, HttpHeaders.CONTENT_TYPE, content.type());
            });
    if (content.length() > 0) {
      spec.contentLength(content.length()).body(body::transferTo);
    }
    return exchange(upstream, spec, body, step.proof());
  }

  @Override
  public TermsReference currentTerms(String applicationId, String authorization) {
    byte[] body =
        read(Owner.ONBOARDING, OwnerPaths.APPLICATION + "/terms", authorization, applicationId);
    try {
      JsonNode terms = json.readTree(body);
      return new TermsReference(
          terms.path("version").asString(""), terms.path("digest").asString(""));
    } catch (JacksonException unreadable) {
      throw new RefusedException(Refusal.UNAVAILABLE, unreadable);
    }
  }

  @Override
  public byte[] termsText(String applicationId, String version, String authorization) {
    return read(
        Owner.DOCUMENT,
        OwnerPaths.APPLICATION + "/terms/{version}",
        authorization,
        applicationId,
        version);
  }

  private byte[] read(Owner owner, String path, String authorization, Object... ids) {
    Upstream upstream = upstream(owner);
    var spec =
        steps
            .get()
            .uri(upstream.base() + path, ids)
            .header(HttpHeaders.AUTHORIZATION, authorization);
    return exchange(upstream, spec, null, Step.Proof.CUSTOMER).body();
  }

  private OwnerAnswer exchange(
      Upstream upstream,
      RestClient.RequestHeadersSpec<?> spec,
      @Nullable SentBody sent,
      Step.Proof proof) {
    CircuitBreaker breaker = upstream.breaker();
    if (!breaker.tryAcquirePermission()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    long started = System.nanoTime();
    try {
      return spec.exchange((request, answer) -> {
        int status = answer.getStatusCode().value();
        // Read before the outcome is recorded: a body that breaks off is one failure, not two.
        byte[] body = answer.getBody().readAllBytes();
        if (status >= 500) {
          breaker.onError(
              System.nanoTime() - started,
              TimeUnit.NANOSECONDS,
              new IOException("status " + status));
        } else {
          breaker.onSuccess(System.nanoTime() - started, TimeUnit.NANOSECONDS);
        }
        return answered(status, answer.getHeaders(), body, proof);
      });
    } catch (RestClientException failed) {
      if (sent != null && sent.broken()) {
        breaker.releasePermission();
        throw new RefusedException(Refusal.INVALID, failed);
      }
      breaker.onError(System.nanoTime() - started, TimeUnit.NANOSECONDS, failed);
      throw new RefusedException(Refusal.UNAVAILABLE, failed);
    }
  }

  private OwnerAnswer answered(int status, HttpHeaders headers, byte[] body, Step.Proof proof) {
    if (status / 100 != 2) {
      throw refusals.of(status, headers, body, proof);
    }
    MediaType type = headers.getContentType();
    return new OwnerAnswer(status, type == null ? null : type.toString(), body);
  }

  private static void set(HttpHeaders headers, String name, @Nullable String value) {
    if (value != null) {
      headers.set(name, value);
    }
  }

  private Upstream upstream(Owner owner) {
    Upstream upstream = upstreams.get(owner);
    if (upstream == null) {
      throw new IllegalStateException("no address of " + owner);
    }
    return upstream;
  }

  private static String ownToken(Upstream upstream) {
    ServiceTokens tokens = upstream.tokens();
    if (tokens == null) {
      throw new IllegalStateException("bff has no token of its own for this owner");
    }
    return "Bearer " + tokens.token();
  }
}
