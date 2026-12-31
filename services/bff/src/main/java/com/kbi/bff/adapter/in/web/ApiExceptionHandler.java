package com.kbi.bff.adapter.in.web;

import com.kbi.bff.domain.Refusal;
import com.kbi.bff.domain.RefusedException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Errors as problem details: the status, a listed reason code and a fixed text, never the words of
 * another service (PRD-004 FR-009, RFC 9457).
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
  private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

  /** How long the app waits before it tries a service that cannot be used now. */
  private static final long RETRY_AFTER_SECONDS = 5;

  @ExceptionHandler
  ResponseEntity<ProblemDetail> refused(RefusedException refused) {
    Refusal refusal = refused.refusal();
    HttpStatus status = RefusalAnswers.status(refusal);
    var answer = ResponseEntity.status(status);
    if (refusal == Refusal.UNAVAILABLE || refused.retryAfterSeconds().isPresent()) {
      answer.header(
          HttpHeaders.RETRY_AFTER,
          Long.toString(refused.retryAfterSeconds().orElse(RETRY_AFTER_SECONDS)));
    }
    if (refusal == Refusal.NO_STEP_TOKEN) {
      answer.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    }
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(status, RefusalAnswers.detail(refusal));
    // The app tells the refusals of one status apart by this code.
    problem.setProperty("reason", refused.reason());
    return answer.body(problem);
  }

  /** A query string that the servlet container cannot read, such as a value without a name. */
  @ExceptionHandler
  ProblemDetail unreadableParameters(InvalidParameterException invalid) {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_REQUEST, "The request parameters cannot be read.");
  }

  @ExceptionHandler
  ProblemDetail unexpected(Exception failed) {
    LOG.error("unexpected failure", failed);
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be completed.");
  }
}
