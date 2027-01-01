package com.kbi.integration.application.service;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.application.port.in.EkycVendorUseCase;
import com.kbi.integration.application.port.out.EkycVendorGateway;
import com.kbi.integration.domain.Faces;
import com.kbi.integration.domain.Operation;

/** The operations of the eKYC vendor. */
public class EkycVendorService implements EkycVendorUseCase {
  private final ProviderCalls calls;
  private final EkycVendorGateway vendor;

  /** Creates the service from its collaborators. */
  public EkycVendorService(ProviderCalls calls, EkycVendorGateway vendor) {
    this.calls = calls;
    this.vendor = vendor;
  }

  @Override
  public Performed<Faces.Text> extractText(
      CallerRequest request, Faces.Image front, Faces.Image back) {
    return calls.perform(
        Operation.EXTRACT_TEXT, request, call -> vendor.extractText(call, front, back));
  }

  @Override
  public Performed<Faces.Score> matchFaces(
      CallerRequest request, Faces.Image portrait, Faces.Image selfie) {
    return calls.perform(
        Operation.MATCH_FACES, request, call -> vendor.matchFaces(call, portrait, selfie));
  }

  @Override
  public Performed<Faces.Score> detectAttack(CallerRequest request, Faces.Image selfie) {
    return calls.perform(
        Operation.DETECT_ATTACK, request, call -> vendor.detectAttack(call, selfie));
  }
}
