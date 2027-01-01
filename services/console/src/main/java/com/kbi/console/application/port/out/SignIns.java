package com.kbi.console.application.port.out;

import com.kbi.console.application.model.SignInRequest;
import java.time.Instant;
import java.util.Optional;

/** The sign-ins under way, each found by its state and used once. */
public interface SignIns {
  /** Stores a sign-in. */
  void create(String state, SignInRequest request, Instant at);

  /** The sign-in of the state, if it was started after the time; it cannot be taken again. */
  Optional<SignInRequest> take(String state, Instant notBefore);

  /** Removes the sign-ins started before the time; returns how many. */
  int removeStartedBefore(Instant time);
}
