package com.kbi.onboarding.application.port.out;

import com.kbi.onboarding.domain.Workflow;
import java.time.Instant;

/** The acceptances of the terms; they are only added (PRD-004 FR-010). */
public interface TermsAcceptances {
  /** Records the acceptance that the workflow carries, for the present stay in its status. */
  void add(Workflow workflow, Instant now);
}
