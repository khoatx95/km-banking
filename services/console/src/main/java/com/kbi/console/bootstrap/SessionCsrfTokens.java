package com.kbi.console.bootstrap;

import com.kbi.console.adapter.in.web.SignedInSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.DefaultCsrfToken;

/** The form token is the one stored with the session, so it needs no cookie of its own. */
class SessionCsrfTokens implements CsrfTokenRepository {
  private static final String HEADER = "X-CSRF-TOKEN";
  private static final String PARAMETER = "_csrf";

  @Override
  public CsrfToken generateToken(HttpServletRequest request) {
    // Without a session nothing can be changed: a token that no request can name.
    return new DefaultCsrfToken(HEADER, PARAMETER, UUID.randomUUID().toString());
  }

  @Override
  public void saveToken(
      @Nullable CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
    // The session holds the token from the moment it is created.
  }

  @Override
  public @Nullable CsrfToken loadToken(HttpServletRequest request) {
    return request.getAttribute(SignedInSession.ATTRIBUTE) instanceof SignedInSession signedIn
        ? new DefaultCsrfToken(HEADER, PARAMETER, signedIn.formToken())
        : null;
  }
}
