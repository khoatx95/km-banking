package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.EarlierStep;
import java.util.Optional;
import java.util.UUID;

/** The idempotency keys of steps with their first responses. */
public interface StepRequests {
  /** The step that the key was used for before. */
  Optional<EarlierStep> find(UUID scope, String key);

  /** Keeps the first response to the key. */
  void keep(UUID scope, String key, EarlierStep step);
}
