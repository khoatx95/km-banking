package com.kbi.bff.application.port.in;

import com.kbi.bff.application.model.OwnerAnswer;
import com.kbi.bff.application.model.StepRequest;

/** Passes one step of the app to the service that owns it. */
public interface RelayStepUseCase {
  /** The owner's success; a refusal is thrown. */
  OwnerAnswer relay(StepRequest request);
}
