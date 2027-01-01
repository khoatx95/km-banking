package com.kbi.integration.adapter.out.provider.client.esignature;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Signatures;

/** What a provider of this capability does; a failure is thrown. */
public interface SignatureClient {
  /** Starts a signing. */
  Answer<Void> startSigning(ProviderCall call, Signatures.Request request);

  /** Reads the evidence. */
  Answer<Signatures.Evidence> evidence(ProviderCall call, Signatures.EvidenceRequest request);
}
