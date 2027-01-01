package com.kbi.onboarding.application.port.in;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.StepRequest;
import java.util.Map;
import java.util.UUID;

/** The steps of the customer and the status (PRD-001 FR-004, FR-008, FR-009). */
public interface CustomerStepUseCase {
  /** The status of the application. */
  ApplicationView status(UUID applicationId);

  /** Records a consent. */
  ApplicationView consent(StepRequest request, String purpose, String textVersion);

  /** Records what the customer entered. */
  ApplicationView enterData(StepRequest request, Map<String, String> values);

  /** Hands the application to the checks. */
  ApplicationView submit(StepRequest request);

  /** Cancels the application, before provisioning. */
  ApplicationView cancel(StepRequest request);
}
