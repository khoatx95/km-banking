package com.kbi.bff.adapter.in.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * What holds for every operation of the API: nothing is stored (PRD-004 NFR-005), a body needs a
 * length that fits its kind, and with the journey switched off only suspending and objecting are
 * served.
 */
public class ApiFilter extends OncePerRequestFilter {
  private static final Pattern FILE =
      Pattern.compile("/v1/(applications|recoveries)/[^/]+/files/[^/]+");
  // What blocks a stolen device or a false recovery has no switch (SAD-005 Deployment). The
  // challenge is part of an objection; a confirmation itself stays behind the flag.
  private static final Pattern ALWAYS =
      Pattern.compile(
          "/v1/recovery-verifications(/[^/]+/attempts)?|/v1/credential-suspensions"
              + "|/v1/applications/[^/]+/recovery-(challenges|objections)");

  private final boolean journeyEnabled;
  private final long jsonBytes;
  private final long fileBytes;

  /** Creates the filter from the flag and the two largest bodies. */
  public ApiFilter(boolean journeyEnabled, long jsonBytes, long fileBytes) {
    this.journeyEnabled = journeyEnabled;
    this.jsonBytes = jsonBytes;
    this.fileBytes = fileBytes;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !request.getRequestURI().startsWith("/v1/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
    long largest = FILE.matcher(request.getRequestURI()).matches() ? fileBytes : jsonBytes;
    if (!journeyEnabled && !ALWAYS.matcher(request.getRequestURI()).matches()) {
      response.setHeader(HttpHeaders.RETRY_AFTER, "60");
      Problems.write(response, HttpStatus.SERVICE_UNAVAILABLE, "The journey is switched off.");
    } else if (request.getHeader(HttpHeaders.TRANSFER_ENCODING) != null) {
      Problems.write(response, HttpStatus.LENGTH_REQUIRED, "The body needs a length.");
    } else if (request.getContentLengthLong() > largest) {
      Problems.write(response, HttpStatus.CONTENT_TOO_LARGE, "The body is too large.");
    } else {
      chain.doFilter(request, response);
    }
  }
}
