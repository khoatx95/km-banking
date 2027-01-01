package com.kbi.audit.application.model;

import com.kbi.audit.domain.ChainBreak;
import org.jspecify.annotations.Nullable;

/** The outcome of one verification of the chain and its signatures (FR-019). */
public record VerificationResult(long checkedTo, @Nullable ChainBreak difference) {
  /** Whether nothing differs. */
  public boolean passed() {
    return difference == null;
  }
}
