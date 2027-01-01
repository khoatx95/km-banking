package com.kbi.application.adapter.in.web;

import com.kbi.application.application.model.InvalidCursorException;
import com.kbi.application.domain.ChipFieldException;
import com.kbi.application.domain.InvalidValueException;
import com.kbi.application.domain.KeyReusedException;
import com.kbi.application.domain.MissingConsentException;
import com.kbi.application.domain.UnknownApplicationException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Errors as problem details, without internal information or personal data (RFC 9457). */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
  private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler
  ProblemDetail chipValue(ChipFieldException refused) {
    return problem(HttpStatus.CONFLICT, "A value read from the chip cannot be changed.");
  }

  @ExceptionHandler
  ProblemDetail consent(MissingConsentException refused) {
    return problem(HttpStatus.CONFLICT, "The consent for this data has not been recorded.");
  }

  @ExceptionHandler
  ProblemDetail keyReused(KeyReusedException refused) {
    return problem(HttpStatus.CONFLICT, "The idempotency key belongs to another request.");
  }

  @ExceptionHandler
  ProblemDetail unknown(UnknownApplicationException missing) {
    return problem(HttpStatus.NOT_FOUND, "No such resource.");
  }

  @ExceptionHandler({InvalidValueException.class, InvalidCursorException.class})
  ProblemDetail invalid(RuntimeException invalid) {
    return problem(HttpStatus.BAD_REQUEST, "A value of the request is not valid.");
  }

  @ExceptionHandler
  ProblemDetail denied(AccessDeniedException refused) {
    LOG.warn("authorization refused: {}", refused.getMessage());
    return problem(HttpStatus.FORBIDDEN, "The caller may not do this.");
  }

  /**
   * A query string that the servlet container cannot read, such as a value without a name, or that
   * the request firewall refuses, such as control characters in a name.
   */
  @ExceptionHandler({InvalidParameterException.class, RequestRejectedException.class})
  ProblemDetail unreadableParameters(RuntimeException invalid) {
    return problem(HttpStatus.BAD_REQUEST, "The request parameters cannot be read.");
  }

  /** A database that refuses, is locked or has no free connection: the caller may try again. */
  @ExceptionHandler({DataAccessException.class, TransactionException.class})
  ProblemDetail database(RuntimeException failed) {
    // The message of a database error can repeat a bound value, so only its kind is logged.
    LOG.error("database access failed: {}", failed.getClass().getSimpleName());
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "The request could not be completed.");
  }

  @ExceptionHandler
  ProblemDetail unexpected(Exception failed) {
    LOG.error("unexpected failure", failed);
    return problem(HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be completed.");
  }

  private static ProblemDetail problem(HttpStatus status, String detail) {
    return ProblemDetail.forStatusAndDetail(status, detail);
  }
}
