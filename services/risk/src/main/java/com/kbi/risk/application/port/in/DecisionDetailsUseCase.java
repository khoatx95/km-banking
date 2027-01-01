package com.kbi.risk.application.port.in;

import com.kbi.risk.domain.RiskDecision;
import java.util.UUID;

/** The details of a decision, as review reads them. */
public interface DecisionDetailsUseCase {
  /** The decision; refuses with UNKNOWN when there is none. */
  RiskDecision decision(UUID decisionId);
}
