package com.kbi.console.bootstrap;

import com.kbi.console.adapter.in.web.SignedInSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/** Logs refused requests, without a cookie, a token or the path's variables. */
final class SecurityEvents {
  private static final Logger LOG = LoggerFactory.getLogger(SecurityEvents.class);

  private SecurityEvents() {}

  /** Without a session the browser is sent to sign in; a form is not sent again. */
  static AuthenticationEntryPoint signIn() {
    return (request, response, failure) -> redirect(response);
  }

  static AccessDeniedHandler denied() {
    return (request, response, failure) -> {
      // A form of an ended session fails its token check: the person signs in again.
      if (!(request.getAttribute(SignedInSession.ATTRIBUTE) instanceof SignedInSession signedIn)) {
        redirect(response);
        return;
      }
      LOG.warn("access denied: {} to subject {}", area(request), signedIn.person().subject());
      response.setStatus(HttpServletResponse.SC_FORBIDDEN);
      response.setContentType("text/plain;charset=UTF-8");
      response.getWriter().write("Not allowed. Go back and reload the page.");
    };
  }

  private static void redirect(HttpServletResponse response) throws IOException {
    response.setStatus(HttpServletResponse.SC_SEE_OTHER);
    response.setHeader(HttpHeaders.LOCATION, "/console/sign-in");
  }

  private static String area(HttpServletRequest request) {
    String[] parts = request.getRequestURI().split("/", 4);
    String area = parts.length > 2 ? parts[1] + "/" + parts[2] : request.getRequestURI();
    return (request.getMethod() + " /" + area).replaceAll("[^A-Za-z0-9 ./_:-]", "?");
  }
}
