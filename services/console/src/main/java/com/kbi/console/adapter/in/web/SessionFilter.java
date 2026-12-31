package com.kbi.console.adapter.in.web;

import com.kbi.console.application.port.in.SessionUseCase;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Finds the session of the cookie and names its person and roles for the request. Without a session
 * the request stays anonymous, and the security rules decide.
 */
public class SessionFilter extends OncePerRequestFilter {
  private static final Logger LOG = LoggerFactory.getLogger(SessionFilter.class);

  private final SessionUseCase sessions;

  /** Creates the filter. */
  public SessionFilter(SessionUseCase sessions) {
    this.sessions = sessions;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    // The health checks read no session.
    return !request.getRequestURI().startsWith("/console");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Optional<SignedInSession> signedIn;
    try {
      signedIn =
          Cookies.value(request, Cookies.SESSION)
              .flatMap(id -> sessions.resume(id).map(found -> new SignedInSession(id, found)));
    } catch (DataAccessException unavailable) {
      LOG.warn("the session store cannot be reached");
      response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
      response.setHeader(HttpHeaders.RETRY_AFTER, "10");
      response.setContentType("text/plain;charset=UTF-8");
      response.getWriter().write("The console is unavailable. Try again in a moment.");
      return;
    }
    signedIn.ifPresent(found -> name(request, found));
    try {
      chain.doFilter(request, response);
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  private static void name(HttpServletRequest request, SignedInSession signedIn) {
    request.setAttribute(SignedInSession.ATTRIBUTE, signedIn);
    List<SimpleGrantedAuthority> authorities =
        signedIn.person().roles().stream()
            .filter(signedIn.person()::holds)
            .map(role -> new SimpleGrantedAuthority("ROLE_" + role.key()))
            .toList();
    Authentication person =
        new PreAuthenticatedAuthenticationToken(signedIn.person().subject(), "", authorities);
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(person);
    SecurityContextHolder.setContext(context);
  }
}
