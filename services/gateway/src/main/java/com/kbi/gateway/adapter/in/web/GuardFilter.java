package com.kbi.gateway.adapter.in.web;

import com.kbi.gateway.application.port.in.AdmitRequestUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/** The address limits, the path check and the size of the body, before a route is chosen. */
public class GuardFilter extends OncePerRequestFilter {
  /** The operations that send a one-time password, for onboarding and for a recovery. */
  private static final Set<String> ONE_TIME_CODE_PATHS =
      Set.of("/api/v1/phone-verifications", "/api/v1/recovery-verifications");

  private final AdmitRequestUseCase admission;
  private final MeterRegistry metrics;
  private final long maxBodyBytes;

  /** Creates the guard filter from its collaborators. */
  public GuardFilter(AdmitRequestUseCase admission, MeterRegistry metrics, long maxBodyBytes) {
    this.admission = admission;
    this.metrics = metrics;
    this.maxBodyBytes = maxBodyBytes;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Optional<String> path = RequestPath.read(request.getRequestURI());
    boolean password = "POST".equals(request.getMethod()) && path.map(this::sends).orElse(false);
    // Every request counts, also one that is refused for another reason afterwards.
    Optional<Duration> wait = admission.admit(request.getRemoteAddr(), password);
    if (wait.isPresent()) {
      response.setHeader(
          HttpHeaders.RETRY_AFTER, Long.toString((wait.get().toMillis() + 999) / 1000));
      refuse(
          response, HttpStatus.TOO_MANY_REQUESTS, "rate", "Too many requests from this address.");
    } else if (path.isEmpty() || !QueryString.readable(request.getQueryString())) {
      refuse(response, HttpStatus.BAD_REQUEST, "path", "The path or query cannot be read.");
    } else if (request.getHeader(HttpHeaders.TRANSFER_ENCODING) != null) {
      refuse(response, HttpStatus.LENGTH_REQUIRED, "length", "The body needs a length.");
    } else if (request.getContentLengthLong() > maxBodyBytes) {
      refuse(response, HttpStatus.CONTENT_TOO_LARGE, "size", "The body is too large.");
    } else {
      chain.doFilter(request, response);
    }
  }

  private boolean sends(String path) {
    String collection = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    return ONE_TIME_CODE_PATHS.contains(collection);
  }

  private void refuse(HttpServletResponse response, HttpStatus status, String reason, String detail)
      throws IOException {
    metrics.counter("kbi.gateway.rejections", "reason", reason).increment();
    Problems.write(response, status, detail);
  }
}
