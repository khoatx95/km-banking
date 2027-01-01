package com.kbi.screening.adapter.in.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A request larger than its operation needs, or of unknown size, is refused. Only the blocklist is
 * a long list.
 */
@Component
class RequestSizeFilter extends OncePerRequestFilter {
  private static final long LIMIT = 16 * 1024;
  private static final long BLOCKLIST_LIMIT = 1024 * 1024;

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    // A proposal and the approver's copy each carry the whole list.
    boolean list =
        ("PUT".equals(request.getMethod()) || "POST".equals(request.getMethod()))
            && request.getRequestURI().startsWith("/v1/blocklist-imports/");
    long limit = list ? BLOCKLIST_LIMIT : LIMIT;
    if (request.getContentLengthLong() > limit || request.getHeader("Transfer-Encoding") != null) {
      response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
      return;
    }
    chain.doFilter(request, response);
  }
}
