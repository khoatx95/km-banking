package com.kbi.console.application.port.in;

import com.kbi.console.application.model.SignInStart;

/** Sign-in through Keycloak (PRD-004 FR-013). */
public interface SignInUseCase {
  /** Starts a sign-in. */
  SignInStart start();

  /**
   * Completes it and returns the value of the new session's cookie.
   *
   * @param state what Keycloak sent back
   * @param browserState what the browser holds from the start; both must be equal
   * @param code the code of Keycloak
   */
  String complete(String state, String browserState, String code);
}
