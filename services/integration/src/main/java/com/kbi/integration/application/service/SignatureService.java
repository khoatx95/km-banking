package com.kbi.integration.application.service;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.application.port.in.SignatureUseCase;
import com.kbi.integration.application.port.out.SignatureGateway;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Signatures;

/** Electronic signing. */
public class SignatureService implements SignatureUseCase {
  private final ProviderCalls calls;
  private final SignatureGateway signatures;

  /** Creates the service from its collaborators. */
  public SignatureService(ProviderCalls calls, SignatureGateway signatures) {
    this.calls = calls;
    this.signatures = signatures;
  }

  @Override
  public Performed<Void> startSigning(CallerRequest request, Signatures.Request signing) {
    return calls.perform(
        Operation.START_SIGNING, request, call -> signatures.startSigning(call, signing));
  }

  @Override
  public Performed<Signatures.Evidence> evidence(
      CallerRequest request, Signatures.EvidenceRequest wanted) {
    return calls.perform(
        Operation.GET_EVIDENCE, request, call -> signatures.evidence(call, wanted));
  }
}
