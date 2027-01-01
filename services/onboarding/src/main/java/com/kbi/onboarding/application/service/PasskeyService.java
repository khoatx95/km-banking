package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.StepRequest;
import com.kbi.onboarding.application.port.in.PasskeyUseCase;
import com.kbi.onboarding.application.port.out.IdentityGateway;
import java.util.UUID;

/** Passes the passkey registration to the identity service and notes that it happened. */
public class PasskeyService implements PasskeyUseCase {
  private final StepFlow flow;
  private final IdentityGateway identity;

  /** Creates the passkey service. */
  public PasskeyService(StepFlow flow, IdentityGateway identity) {
    this.flow = flow;
    this.identity = identity;
  }

  @Override
  public String options(UUID applicationId) {
    flow.view(applicationId);
    return identity.passkeyOptions(applicationId);
  }

  @Override
  public ApplicationView register(StepRequest request, String credential) {
    return flow.draftStep(
        request,
        "passkey",
        key -> identity.registerPasskey(request.applicationId(), credential),
        workflow -> workflow.with(workflow.steps().withPasskey()));
  }
}
