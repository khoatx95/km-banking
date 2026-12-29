package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.adapter.out.provider.client.esignature.SignatureClient;
import com.kbi.integration.application.port.out.SignatureGateway;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;
import com.kbi.integration.domain.Signatures;

/** The esignature client within its lanes. */
public class LanedSignature implements SignatureGateway {
  private final Lanes lanes;
  private final SignatureClient client;

  /** Creates the gateway from its collaborators. */
  public LanedSignature(Lanes lanes, SignatureClient client) {
    this.lanes = lanes;
    this.client = client;
  }

  @Override
  public Reply<Void> startSigning(ProviderCall call, Signatures.Request request) {
    return lanes.run(Operation.START_SIGNING, attempt -> client.startSigning(call, request));
  }

  @Override
  public Reply<Signatures.Evidence> evidence(
      ProviderCall call, Signatures.EvidenceRequest request) {
    return lanes.run(Operation.GET_EVIDENCE, attempt -> client.evidence(call, request));
  }
}
