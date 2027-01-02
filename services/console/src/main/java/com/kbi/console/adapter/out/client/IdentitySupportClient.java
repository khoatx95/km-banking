package com.kbi.console.adapter.out.client;

import com.kbi.console.application.port.out.CredentialSupport;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import com.kbi.console.domain.SupportOutcome;
import com.kbi.console.domain.SupportReason;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** The operations of identity for the role support. */
public class IdentitySupportClient implements CredentialSupport {
  private final ServiceCalls identity;

  /** Creates the client. */
  public IdentitySupportClient(ServiceCalls identity) {
    this.identity = identity;
  }

  @Override
  public SupportOutcome suspend(String token, String phoneNumber, SupportReason reason) {
    return send(
        token,
        "/v1/support-suspensions",
        Map.of("phoneNumber", phoneNumber, "reasonCode", reason.name()));
  }

  @Override
  public SupportOutcome object(String token, String phoneNumber) {
    return send(token, "/v1/support-objections", Map.of("phoneNumber", phoneNumber));
  }

  private SupportOutcome send(String token, String path, Map<String, String> body) {
    SupportOutcome outcome = identity.post(token, path, body, Answered.class).outcome();
    if (outcome == null) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return outcome;
  }

  /** The answer as identity sends it. */
  record Answered(@Nullable SupportOutcome outcome) {}
}
