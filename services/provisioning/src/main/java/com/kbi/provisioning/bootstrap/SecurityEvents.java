package com.kbi.provisioning.bootstrap;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

/** Logs refused requests, without the token or the path's variables. */
final class SecurityEvents {
  private static final Logger LOG = LoggerFactory.getLogger(SecurityEvents.class);

  private SecurityEvents() {}

  static AuthenticationEntryPoint unauthenticated() {
    var answer = new BearerTokenAuthenticationEntryPoint();
    return (request, response, failure) -> {
      LOG.warn("authentication failed: {}", operation(request));
      answer.commence(request, response, failure);
    };
  }

  static AccessDeniedHandler denied() {
    var answer = new BearerTokenAccessDeniedHandler();
    AuthenticationEntryPoint noToken = unauthenticated();
    return (request, response, failure) -> {
      // A CSRF refusal means that the request carried no bearer token: it is unauthenticated.
      if (failure instanceof CsrfException) {
        noToken.commence(request, response, new InsufficientAuthenticationException("no token"));
        return;
      }
      var caller = request.getUserPrincipal();
      LOG.warn(
          "access denied: {} to subject {}",
          operation(request),
          caller == null ? "unknown" : clean(caller.getName()));
      answer.handle(request, response, failure);
      // The contract answers with a problem document (RFC 9457); the handler leaves the body empty.
      response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
      response.getWriter().write("{\"title\":\"Forbidden\",\"status\":403}");
    };
  }

  private static String operation(HttpServletRequest request) {
    String path = request.getRequestURI();
    int variable = path.indexOf('/', "/v1/".length());
    return clean(request.getMethod() + " " + (variable < 0 ? path : path.substring(0, variable)));
  }

  private static String clean(String value) {
    return value.replaceAll("[^A-Za-z0-9 ./_:-]", "?");
  }
}
