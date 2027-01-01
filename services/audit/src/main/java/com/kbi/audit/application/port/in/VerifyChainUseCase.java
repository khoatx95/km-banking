package com.kbi.audit.application.port.in;

import com.kbi.audit.application.model.VerificationResult;

/** Verifies the hashes and signatures (FR-019). */
public interface VerifyChainUseCase {
  /** Verifies the whole chain that is kept. */
  VerificationResult verify();
}
