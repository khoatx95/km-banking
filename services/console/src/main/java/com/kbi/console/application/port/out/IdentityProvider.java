package com.kbi.console.application.port.out;

import com.kbi.console.application.model.SignInRequest;
import com.kbi.console.application.model.SignedIn;
import com.kbi.console.application.model.Tokens;
import java.net.URI;

/** Keycloak, where staff sign in (DEC-039 Q4). */
public interface IdentityProvider {
  /** Where the browser goes for a fresh sign-in with a second factor. */
  URI signInAddress(String state, SignInRequest request);

  /** Exchanges the code for tokens and checks the ID token against the sign-in. */
  SignedIn redeem(String code, SignInRequest request);

  /** New tokens for the session. */
  Tokens renew(Tokens tokens);

  /** A token of the person with one audience, for one service. */
  String tokenFor(Tokens tokens, String audience);

  /** Ends the session at Keycloak. */
  void end(Tokens tokens);
}
