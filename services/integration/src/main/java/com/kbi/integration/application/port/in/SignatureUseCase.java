package com.kbi.integration.application.port.in;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.domain.Signatures;

/** Electronic signing. */
public interface SignatureUseCase {
  /** Starts a signing. */
  Performed<Void> startSigning(CallerRequest request, Signatures.Request signing);

  /** Reads the signature evidence. */
  Performed<Signatures.Evidence> evidence(CallerRequest request, Signatures.EvidenceRequest wanted);
}
