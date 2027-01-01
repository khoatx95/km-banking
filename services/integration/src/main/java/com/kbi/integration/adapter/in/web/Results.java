package com.kbi.integration.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.domain.Outcome;
import com.kbi.integration.domain.Reply;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

/** Turns a reply into the response of its outcome (SAD-002 Results). */
final class Results {
  private Results() {}

  /** The body of a definite outcome. */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Result<T>(
      UUID operationId,
      Outcome outcome,
      @Nullable String providerReference,
      Instant at,
      List<String> reasonCodes,
      @Nullable T result) {}

  static <T> ResponseEntity<Object> of(Performed<T> performed) {
    Reply<T> reply = performed.reply();
    return switch (reply.outcome()) {
      case SUCCEEDED, DECLINED ->
          ResponseEntity.ok(
              new Result<>(
                  performed.operationId(),
                  reply.outcome(),
                  reply.providerReference(),
                  performed.at(),
                  reply.reasonCodes(),
                  reply.result()));
      case INVALID_REQUEST ->
          problem(performed, HttpStatus.UNPROCESSABLE_CONTENT, "The provider refused the data.");
      case UNAVAILABLE ->
          problem(performed, HttpStatus.SERVICE_UNAVAILABLE, "The provider cannot be used now.");
      case OUTCOME_UNKNOWN ->
          problem(performed, HttpStatus.GATEWAY_TIMEOUT, "The provider may have acted.");
    };
  }

  private static ResponseEntity<Object> problem(
      Performed<?> performed, HttpStatus status, String detail) {
    Reply<?> reply = performed.reply();
    ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
    body.setProperty("outcome", reply.outcome().name());
    body.setProperty("operationId", performed.operationId().toString());
    body.setProperty("reasonCodes", reply.reasonCodes());
    var response = ResponseEntity.status(status);
    var retryAfter = reply.retryAfter();
    if (retryAfter != null) {
      response.header(HttpHeaders.RETRY_AFTER, Long.toString(Math.max(1, retryAfter.toSeconds())));
    }
    return response.body(body);
  }
}
