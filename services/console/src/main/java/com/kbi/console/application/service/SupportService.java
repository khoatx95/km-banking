package com.kbi.console.application.service;

import com.kbi.console.application.port.in.SupportUseCase;
import com.kbi.console.application.port.out.CredentialSupport;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import com.kbi.console.domain.SupportOutcome;
import com.kbi.console.domain.SupportReason;
import java.util.regex.Pattern;

/** Support's steps, each with a token of the person that reaches identity only. */
public class SupportService implements SupportUseCase {
  private static final String AUDIENCE = "identity";
  private static final Pattern NUMBER = Pattern.compile("\\+[1-9][0-9]{7,14}");

  private final SessionService sessions;
  private final CredentialSupport identity;

  /** Creates the service. */
  public SupportService(SessionService sessions, CredentialSupport identity) {
    this.sessions = sessions;
    this.identity = identity;
  }

  @Override
  public SupportOutcome suspend(String sessionId, String phoneNumber, SupportReason reason) {
    String number = checked(phoneNumber);
    return identity.suspend(sessions.tokenFor(sessionId, AUDIENCE), number, reason);
  }

  @Override
  public SupportOutcome object(String sessionId, String phoneNumber) {
    String number = checked(phoneNumber);
    return identity.object(sessions.tokenFor(sessionId, AUDIENCE), number);
  }

  private static String checked(String phoneNumber) {
    String number = phoneNumber.replace(" ", "");
    if (!NUMBER.matcher(number).matches()) {
      throw new RefusedException(Refusal.INVALID);
    }
    return number;
  }
}
