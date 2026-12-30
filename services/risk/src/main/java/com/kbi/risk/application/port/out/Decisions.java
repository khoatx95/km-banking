package com.kbi.risk.application.port.out;

import com.kbi.risk.domain.RiskDecision;
import java.util.Optional;
import java.util.UUID;

/** The stored decisions with their inputs. */
public interface Decisions {
  /** Stores a new decision. */
  void save(RiskDecision decision);

  /** The decision under that identifier. */
  Optional<RiskDecision> find(UUID decisionId);

  /** The decision that answered the command of the application. */
  Optional<RiskDecision> answering(UUID applicationId, UUID commandId);
}
