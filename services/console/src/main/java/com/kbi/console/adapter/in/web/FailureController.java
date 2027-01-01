package com.kbi.console.adapter.in.web;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.ModelAndView;

/**
 * What fails before a page is reached, such as a form that cannot be read: the same fixed words for
 * every case, as a page or as a problem document (RFC 9457), and nothing about the failure.
 */
@Controller
class FailureController implements ErrorController {
  private static final String WORDS = "Something went wrong. Nothing further is shown.";

  // The failed request keeps its method; reading and changing requests are mapped apart.
  @RequestMapping(
      path = "/error",
      method = {RequestMethod.GET, RequestMethod.HEAD, RequestMethod.OPTIONS})
  Object failedToRead(HttpServletRequest request, HttpServletResponse response) {
    return answer(request, response);
  }

  @RequestMapping(
      path = "/error",
      method = {RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE})
  Object failedToChange(HttpServletRequest request, HttpServletResponse response) {
    return answer(request, response);
  }

  private static Object answer(HttpServletRequest request, HttpServletResponse response) {
    Object code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
    HttpStatus status =
        code instanceof Integer number ? HttpStatus.valueOf(number) : HttpStatus.NOT_FOUND;
    String accepted = request.getHeader(HttpHeaders.ACCEPT);
    if (accepted == null || !accepted.contains(MediaType.TEXT_HTML_VALUE)) {
      return ResponseEntity.status(status)
          .contentType(MediaType.APPLICATION_PROBLEM_JSON)
          .body(ProblemDetail.forStatusAndDetail(status, WORDS));
    }
    response.setStatus(status.value());
    return new ModelAndView("error");
  }
}
