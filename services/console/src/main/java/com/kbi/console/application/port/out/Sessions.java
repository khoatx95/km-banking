package com.kbi.console.application.port.out;

import com.kbi.console.application.model.Session;
import com.kbi.console.application.model.Tokens;
import java.time.Instant;
import java.util.Optional;

/**
 * The sessions of staff. A session is found by the value of its cookie, which is kept only as a
 * hash; its tokens are kept only encrypted.
 */
public interface Sessions {
  /** Stores a new session. */
  void create(String id, Session session, Tokens tokens);

  /** The session of the cookie, if there is one. */
  Optional<Session> find(String id);

  /** Records a request of the session. */
  void seen(String id, Instant at);

  /** The tokens of the session, with its row locked until the transaction ends. */
  Optional<Tokens> tokensForRenewal(String id);

  /** Replaces the tokens of the session. */
  void renewed(String id, Tokens tokens);

  /** Removes the session and returns its tokens, to end it at Keycloak. */
  Optional<Tokens> remove(String id);

  /** Removes sessions that were last seen or authenticated before the times; returns how many. */
  int removeEnded(Instant seenBefore, Instant authenticatedBefore);
}
