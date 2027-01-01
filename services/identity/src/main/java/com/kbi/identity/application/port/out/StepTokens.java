package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.StepToken;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Signs the step tokens of customers. */
public interface StepTokens {
  /** A token for the customer's steps of one application. */
  StepToken issue(UUID applicationId, UUID subjectId, Instant now);

  /** The key set with the public key only. */
  Map<String, Object> publicKeys();
}
