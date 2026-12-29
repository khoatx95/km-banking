package com.kbi.audit.adapter.in.web;

import com.kbi.audit.domain.HoldConflictException;
import com.kbi.audit.domain.SamePersonException;
import com.kbi.audit.domain.UnknownHoldException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Errors as problem details, without internal information (RFC 9457). */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
  private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler
  ProblemDetail samePerson(SamePersonException refused) {
    return problem(HttpStatus.FORBIDDEN, "A second person has to confirm the request.");
  }

  @ExceptionHandler
  ProblemDetail conflict(HoldConflictException conflict) {
    return problem(HttpStatus.CONFLICT, "The request conflicts with one that exists.");
  }

  @ExceptionHandler({UnknownHoldException.class, SearchDisabledException.class})
  ProblemDetail notFound(RuntimeException missing) {
    return problem(HttpStatus.NOT_FOUND, "No such resource.");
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
    LOG.error("database access failed", failed);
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
