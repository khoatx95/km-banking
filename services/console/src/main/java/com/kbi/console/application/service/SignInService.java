package com.kbi.console.application.service;

import com.kbi.console.application.model.Session;
import com.kbi.console.application.model.SignInRequest;
import com.kbi.console.application.model.SignInStart;
import com.kbi.console.application.model.SignedIn;
import com.kbi.console.application.port.in.SignInUseCase;
import com.kbi.console.application.port.out.IdentityProvider;
import com.kbi.console.application.port.out.Randoms;
import com.kbi.console.application.port.out.Sessions;
import com.kbi.console.application.port.out.SignIns;
import com.kbi.console.application.port.out.Signals;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** Sign-in with the authorization code flow and PKCE; no session without a second factor. */
public class SignInService implements SignInUseCase {
  private static final Duration SIGN_IN_TIME = Duration.ofMinutes(5);
  // The sign-in time may lie this far before the start: the clocks of two machines differ.
  private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);

  private final Ports ports;
  private final Clock clock;

  /** What the sign-in needs. */
  public record Ports(
      IdentityProvider identity,
      SignIns signIns,
      Sessions sessions,
      Randoms randoms,
      Signals signals) {}

  /** Creates the service. */
  public SignInService(Ports ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  @Override
  public SignInStart start() {
    String state = ports.randoms().token();
    var request = new SignInRequest(ports.randoms().token(), ports.randoms().token());
    ports.signIns().create(state, request, clock.instant());
    return new SignInStart(ports.identity().signInAddress(state, request), state);
  }

  @Override
  public String complete(String state, String browserState, String code) {
    // Without this, a link could sign a person in to the session of someone else.
    if (!MessageDigest.isEqual(
        state.getBytes(StandardCharsets.UTF_8), browserState.getBytes(StandardCharsets.UTF_8))) {
      throw refused(Refusal.SIGN_IN);
    }
    Instant now = clock.instant();
    SignInRequest request =
        ports
            .signIns()
            .take(state, now.minus(SIGN_IN_TIME))
            .orElseThrow(() -> refused(Refusal.SIGN_IN));
    SignedIn signedIn = redeemed(code, request);
    // The authentication has to be the one that was just asked for, not an earlier one of
    // Keycloak's own single sign-on session.
    boolean fresh = signedIn.authenticatedAt().isAfter(now.minus(SIGN_IN_TIME).minus(CLOCK_SKEW));
    if (!signedIn.secondFactor() || !fresh || signedIn.person().roles().isEmpty()) {
      ports.identity().end(signedIn.tokens());
      throw refused(Refusal.NOT_STAFF);
    }
    String id = ports.randoms().token();
    ports
        .sessions()
        .create(
            id,
            new Session(
                signedIn.person(), ports.randoms().token(), signedIn.authenticatedAt(), now),
            signedIn.tokens());
    ports.signals().signedIn();
    return id;
  }

  // A refusal of Keycloak counts as a refused sign-in too.
  private SignedIn redeemed(String code, SignInRequest request) {
    try {
      return ports.identity().redeem(code, request);
    } catch (RefusedException refused) {
      ports.signals().signInRefused(refused.refusal());
      throw refused;
    }
  }

  private RefusedException refused(Refusal why) {
    ports.signals().signInRefused(why);
    return new RefusedException(why);
  }
}
