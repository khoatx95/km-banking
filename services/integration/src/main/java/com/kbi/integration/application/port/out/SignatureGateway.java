package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;
import com.kbi.integration.domain.Signatures;

/** The signature service. Every call passes the limits of its adapter. */
public interface SignatureGateway {
  /** Starts the signing of a digest. */
  Reply<Void> startSigning(ProviderCall call, Signatures.Request request);

  /** Reads the signature and its evidence. */
  Reply<Signatures.Evidence> evidence(ProviderCall call, Signatures.EvidenceRequest request);
}
