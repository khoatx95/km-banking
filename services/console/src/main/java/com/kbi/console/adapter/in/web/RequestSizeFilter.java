package com.kbi.console.adapter.in.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import org.springframework.web.filter.OncePerRequestFilter;

/** A request larger than any operation needs, or of unknown size, is refused. */
public class RequestSizeFilter extends OncePerRequestFilter {
  private static final long LIMIT = 16 * 1024;
  // A blocklist file of 1 MB and the fields around it; spring.servlet.multipart holds the same.
  private static final long FILE_LIMIT = 1040 * 1024;
  private static final Pattern FILE_FORM =
      Pattern.compile("/console/blocklist(/[0-9a-f-]{36}/approval)?");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    boolean file =
        "POST".equals(request.getMethod()) && FILE_FORM.matcher(request.getRequestURI()).matches();
    if (request.getContentLengthLong() > (file ? FILE_LIMIT : LIMIT)
        || request.getHeader("Transfer-Encoding") != null) {
      response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
      return;
    }
    chain.doFilter(request, response);
  }
}
