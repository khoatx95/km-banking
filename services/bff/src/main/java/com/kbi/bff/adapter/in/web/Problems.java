package com.kbi.bff.adapter.in.web;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

/** A refusal before the request reaches a controller, as a problem detail (RFC 9457). */
final class Problems {
  private Problems() {}

  /** Writes the refusal; the detail is a fixed text and never holds a value of the request. */
  static void write(HttpServletResponse response, HttpStatus status, String detail)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.getWriter().write(body(status, detail));
  }

  static String body(HttpStatus status, String detail) {
    return "{\"title\":\""
        + status.getReasonPhrase()
        + "\",\"status\":"
        + status.value()
        + ",\"detail\":\""
        + detail
        + "\"}";
  }
}
