package com.kbi.identity.application.service;

import com.kbi.identity.application.port.in.PublicKeysUseCase;
import com.kbi.identity.application.port.out.StepTokens;
import java.util.Map;

/** Publishes the public keys of the step tokens. */
public class KeyService implements PublicKeysUseCase {
  private final StepTokens tokens;

  /** Creates the key service from its signer. */
  public KeyService(StepTokens tokens) {
    this.tokens = tokens;
  }

  @Override
  public Map<String, Object> keySet() {
    return tokens.publicKeys();
  }
}
