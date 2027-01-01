package com.kbi.onboarding.application.port.out;

import com.kbi.onboarding.application.model.EarlierStep;
import java.util.Optional;
import java.util.UUID;

/** The idempotency keys of steps with their first response (PRD-001 FR-004). */
public interface StepRequests {
  /** The earlier request with the key, in the scope of an application or of a subject. */
  Optional<EarlierStep> find(UUID scope, String key);

  /** Remembers the request and its response. */
  void keep(UUID scope, String key, EarlierStep step);
}
