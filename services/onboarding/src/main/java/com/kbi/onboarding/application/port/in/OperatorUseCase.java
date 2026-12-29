package com.kbi.onboarding.application.port.in;

import com.kbi.onboarding.application.model.ApplicationView;
import java.util.UUID;

/** What an operator does with an application in manual recovery (PRD-001 FR-010, FR-037). */
public interface OperatorUseCase {
  /** Tries the provisioning again. */
  ApplicationView retry(UUID applicationId, String operator);

  /** Gives the application up and undoes what was created. */
  ApplicationView abandon(UUID applicationId, String operator);
}
