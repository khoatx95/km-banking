package com.kbi.onboarding.application.port.in;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.StepRequest;
import com.kbi.onboarding.domain.Terms;
import java.util.UUID;

/** The acceptance of the terms before they are signed (PRD-004 FR-010, FR-011). */
public interface TermsUseCase {
  /** The version and digest that the customer of the application has to accept now. */
  Terms toAccept(UUID applicationId);

  /** Records the acceptance and asks for the signature; other terms than these are refused. */
  ApplicationView accept(StepRequest request, Terms seen);
}
