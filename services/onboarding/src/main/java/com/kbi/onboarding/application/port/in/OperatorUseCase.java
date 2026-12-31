package com.kbi.onboarding.application.port.in;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.Position;
import com.kbi.onboarding.application.model.RecoveryPage;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What an operator does with an application in manual recovery (PRD-001 FR-010, FR-037). */
public interface OperatorUseCase {
  /** A page of the applications that wait for an operator, the longest waiting first. */
  RecoveryPage waiting(@Nullable Position after, int limit);

  /** Tries the provisioning again. */
  ApplicationView retry(UUID applicationId, String operator);

  /** Gives the application up and undoes what was created. */
  ApplicationView abandon(UUID applicationId, String operator);
}
