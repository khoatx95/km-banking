package com.kbi.onboarding.application.port.in;

import com.kbi.onboarding.application.model.StartRequest;
import com.kbi.onboarding.application.model.Started;

/** Starting an application (PRD-001 FR-001). */
public interface StartUseCase {
  /** The open application of the verified phone number, or a new one. */
  Started start(StartRequest request);
}
