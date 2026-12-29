package com.kbi.audit.application.port.in;

import com.kbi.audit.application.model.VerificationResult;
import java.time.Instant;

/** Checks the hashes and signatures of a restored backup, without writing to it (AC-017). */
public interface CheckRestoredCopyUseCase {
  /** Checks the chain of a copy whose backup was taken at {@code takenAt}. */
  VerificationResult check(Instant takenAt);
}
