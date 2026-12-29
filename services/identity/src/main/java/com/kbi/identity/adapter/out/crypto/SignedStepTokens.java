package com.kbi.identity.adapter.out.crypto;

import com.kbi.identity.application.model.StepToken;
import com.kbi.identity.application.port.out.StepTokens;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Step tokens of five minutes: which claims they carry and for whom. */
public class SignedStepTokens implements StepTokens {
  private static final Duration LIFETIME = Duration.ofMinutes(5);

  private final JwsSigner signer;
  private final List<String> audiences;

  /**
   * Creates the issuer.
   *
   * @param signer signs the claims
   * @param audiences the services that take the token
   */
  public SignedStepTokens(JwsSigner signer, List<String> audiences) {
    this.signer = signer;
    this.audiences = List.copyOf(audiences);
  }

  @Override
  public StepToken issue(UUID applicationId, UUID subjectId, Instant now) {
    Instant issued = now.truncatedTo(ChronoUnit.SECONDS);
    Instant expires = issued.plus(LIFETIME);
    Map<String, Object> claims = new LinkedHashMap<>();
    claims.put("iss", "identity");
    claims.put("sub", subjectId.toString());
    claims.put("aud", audiences);
    claims.put("app", applicationId.toString());
    claims.put("jti", UUID.randomUUID().toString());
    claims.put("iat", issued);
    claims.put("exp", expires);
    return new StepToken(signer.sign(claims), expires);
  }

  @Override
  public Map<String, Object> publicKeys() {
    return signer.publicKeys();
  }
}
