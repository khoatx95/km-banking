package com.kbi.console.adapter.in.web;

import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;

/** A refused step is a page with fixed words; words of another service are never shown. */
@ControllerAdvice
public class Refusals {
  private static final Logger LOG = LoggerFactory.getLogger(Refusals.class);

  private static final Map<Refusal, Answer> ANSWERS =
      Map.of(
          Refusal.SIGN_IN,
          new Answer(HttpStatus.BAD_REQUEST, "The sign-in was not completed. Sign in again."),
          Refusal.NOT_STAFF,
          new Answer(
              HttpStatus.FORBIDDEN,
              "Access needs a second factor and a role of the console. Sign in again."),
          Refusal.NO_SESSION,
          new Answer(HttpStatus.UNAUTHORIZED, "The session has ended. Sign in again."),
          Refusal.FORBIDDEN,
          new Answer(HttpStatus.FORBIDDEN, "Your role does not allow this."),
          Refusal.UNKNOWN,
          new Answer(HttpStatus.NOT_FOUND, "There is no such entry."),
          Refusal.CONFLICT,
          new Answer(
              HttpStatus.CONFLICT,
              "Nothing was changed: someone else acted, or the step does not apply any more."),
          Refusal.INVALID,
          new Answer(HttpStatus.BAD_REQUEST, "The values were not accepted."),
          Refusal.UNAVAILABLE,
          new Answer(HttpStatus.SERVICE_UNAVAILABLE, "This area is unavailable. Try again."));

  @ExceptionHandler(RefusedException.class)
  Object refused(
      RefusedException refusal, HttpServletRequest request, HttpServletResponse response) {
    if (refusal.refusal() == Refusal.SIGN_IN || refusal.refusal() == Refusal.NOT_STAFF) {
      LOG.warn("sign-in refused: {}", refusal.refusal());
    }
    return page(refusal.refusal(), request, response);
  }

  @ExceptionHandler(DataAccessException.class)
  Object unavailable(HttpServletRequest request, HttpServletResponse response) {
    LOG.warn("the session store cannot be reached");
    return page(Refusal.UNAVAILABLE, request, response);
  }

  @ExceptionHandler({
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class
  })
  Object unreadable(HttpServletRequest request, HttpServletResponse response) {
    return page(Refusal.INVALID, request, response);
  }

  // A browser gets the page; another caller the same words as a problem document (RFC 9457).
  private static Object page(
      Refusal refusal, HttpServletRequest request, HttpServletResponse response) {
    Answer answer = ANSWERS.getOrDefault(refusal, new Answer(HttpStatus.BAD_REQUEST, ""));
    if (refusal == Refusal.UNAVAILABLE) {
      response.setHeader(HttpHeaders.RETRY_AFTER, "10");
    }
    String accepted = request.getHeader(HttpHeaders.ACCEPT);
    if (accepted == null || !accepted.contains(MediaType.TEXT_HTML_VALUE)) {
      return ResponseEntity.status(answer.status())
          .contentType(MediaType.APPLICATION_PROBLEM_JSON)
          .body(ProblemDetail.forStatusAndDetail(answer.status(), answer.message()));
    }
    response.setStatus(answer.status().value());
    ModelAndView view = new ModelAndView("console/refused");
    view.addObject("message", answer.message());
    view.addObject("back", back(request.getRequestURI()));
    view.addObject("staff", request.getAttribute(SignedInSession.ATTRIBUTE));
    return view;
  }

  /** The list of the area in which the step was refused. */
  private static String back(String path) {
    if (path.startsWith("/console/cases")) {
      return "/console/cases";
    }
    return path.startsWith("/console/applications") ? "/console/applications" : "/console";
  }

  private record Answer(HttpStatus status, String message) {}
}
