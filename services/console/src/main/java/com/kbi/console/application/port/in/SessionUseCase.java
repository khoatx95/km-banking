package com.kbi.console.application.port.in;

import com.kbi.console.application.model.Session;
import java.util.Optional;

/** The sessions of staff. */
public interface SessionUseCase {
  /** The session of the cookie, if it has not ended; the request counts as activity. */
  Optional<Session> resume(String id);

  /** Ends the session here and at Keycloak. */
  void signOut(String id);
}
