package com.kbi.identity.application.port.in;

import com.kbi.identity.domain.OwnerOutcome;
import java.util.UUID;

/** What other services may read about an applicant (SAD-001 REST). */
public interface CustomerContactUseCase {
  /** The result of the check of the number's owner. */
  OwnerOutcome ownerOutcome(UUID applicationId);

  /** The verified phone number. */
  String phoneNumber(UUID applicationId);
}
