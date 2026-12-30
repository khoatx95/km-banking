package com.kbi.provisioning.application.port.in;

import com.kbi.provisioning.application.model.Delivery;
import java.time.Instant;
import java.util.UUID;

/** What risk, review and document publish about an application (PRD-001 FR-035). */
public interface EvidenceUseCase {
  /** The rules decided. */
  void decided(Delivery delivery, UUID decisionId, String outcome, Instant at);

  /** Two reviewers answered. */
  void reviewed(Delivery delivery, String outcome, Instant at);

  /** The customer signed the terms. */
  void signed(Delivery delivery, String termsDigest, Instant at);

  /** The signature was voided. */
  void voided(Delivery delivery, Instant at);
}
