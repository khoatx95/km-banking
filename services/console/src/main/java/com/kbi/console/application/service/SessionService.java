package com.kbi.console.application.service;

import com.kbi.console.application.model.Session;
import com.kbi.console.application.model.Tokens;
import com.kbi.console.application.port.in.CleanUpUseCase;
import com.kbi.console.application.port.in.SessionUseCase;
import com.kbi.console.application.port.out.IdentityProvider;
import com.kbi.console.application.port.out.Sessions;
import com.kbi.console.application.port.out.SignIns;
import com.kbi.console.application.port.out.Signals;
import com.kbi.console.application.port.out.UnitOfWork;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import com.kbi.console.domain.SessionLimits;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** The life of a session, and the token that a call of the session carries. */
public class SessionService implements SessionUseCase, CleanUpUseCase {
  private static final Duration SIGN_IN_TIME = Duration.ofMinutes(5);
  // A token is renewed this long before it ends, so that no call carries one that just ran out.
  private static final Duration RENEW_BEFORE = Duration.ofSeconds(30);

  private final Ports ports;
  private final SessionLimits limits;
  private final Clock clock;

  /** What the sessions need. */
  public record Ports(
      UnitOfWork unitOfWork,
      Sessions sessions,
      SignIns signIns,
      IdentityProvider identity,
      Signals signals) {}

  /** Creates the service. */
  public SessionService(Ports ports, SessionLimits limits, Clock clock) {
    this.ports = ports;
    this.limits = limits;
    this.clock = clock;
  }

  @Override
  public Optional<Session> resume(String id) {
    Instant now = clock.instant();
    Optional<Session> found = ports.sessions().find(id);
    if (found.isEmpty()) {
      return found;
    }
    Session session = found.get();
    if (limits.ended(session.authenticatedAt(), session.lastSeenAt(), now)) {
      end(id, false);
      return Optional.empty();
    }
    ports.sessions().seen(id, now);
    return found;
  }

  @Override
  public void signOut(String id) {
    end(id, true);
  }

  /** A token of the session's person with the service as its only audience. */
  public String tokenFor(String id, String audience) {
    Tokens tokens;
    try {
      tokens = held(id);
    } catch (RefusedException refused) {
      // Keycloak has ended the session, so this one ends too.
      if (refused.refusal() == Refusal.NO_SESSION) {
        end(id, false);
      }
      throw refused;
    }
    return ports.identity().tokenFor(tokens, audience);
  }

  // The lock on the row makes two requests at once renew the token only once.
  private Tokens held(String id) {
    return ports
        .unitOfWork()
        .execute(() -> {
          Tokens held =
              ports
                  .sessions()
                  .tokensForRenewal(id)
                  .orElseThrow(() -> new RefusedException(Refusal.NO_SESSION));
          if (held.accessExpiresAt().isAfter(clock.instant().plus(RENEW_BEFORE))) {
            return held;
          }
          Tokens renewed = ports.identity().renew(held);
          ports.sessions().renewed(id, renewed);
          return renewed;
        });
  }

  @Override
  public void removeEnded() {
    Instant now = clock.instant();
    ports.sessions().removeEnded(now.minus(limits.idle()), now.minus(limits.total()));
    ports.signIns().removeStartedBefore(now.minus(SIGN_IN_TIME));
  }

  private void end(String id, boolean signedOut) {
    ports
        .sessions()
        .remove(id)
        .ifPresent(tokens -> {
          ports.signals().sessionEnded(signedOut);
          ports.identity().end(tokens);
        });
  }
}
