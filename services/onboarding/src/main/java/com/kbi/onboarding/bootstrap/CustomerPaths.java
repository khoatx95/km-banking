package com.kbi.onboarding.bootstrap;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/** The operations that take the customer's step token. */
final class CustomerPaths {
  private CustomerPaths() {}

  static RequestMatcher matchers(String application) {
    var path = PathPatternRequestMatcher.withDefaults();
    return new OrRequestMatcher(
        path.matcher(HttpMethod.GET, application),
        path.matcher(HttpMethod.POST, application + "/consents"),
        path.matcher(HttpMethod.POST, application + "/data"),
        path.matcher(HttpMethod.POST, application + "/passkey-options"),
        path.matcher(HttpMethod.POST, application + "/passkeys"),
        path.matcher(HttpMethod.POST, application + "/submissions"),
        path.matcher(HttpMethod.GET, application + "/terms"),
        path.matcher(HttpMethod.POST, application + "/terms-acceptances"),
        path.matcher(HttpMethod.POST, application + "/cancellations"));
  }
}
