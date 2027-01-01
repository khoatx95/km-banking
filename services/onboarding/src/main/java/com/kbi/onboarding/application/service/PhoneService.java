package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.CodeSent;
import com.kbi.onboarding.application.port.in.PhoneUseCase;
import com.kbi.onboarding.application.port.out.IdentityGateway;
import java.util.UUID;

/** Passes the one-time password steps to the identity service, which owns them. */
public class PhoneService implements PhoneUseCase {
  private final IdentityGateway identity;

  /** Creates the phone service. */
  public PhoneService(IdentityGateway identity) {
    this.identity = identity;
  }

  @Override
  public CodeSent sendCode(String phoneNumber) {
    return identity.sendCode(phoneNumber);
  }

  @Override
  public void confirmCode(UUID verificationId, String code) {
    identity.confirmCode(verificationId, code);
  }
}
