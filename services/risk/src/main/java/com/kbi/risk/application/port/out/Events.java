package com.kbi.risk.application.port.out;

import com.kbi.risk.domain.RiskDecision;

/** The events risk publishes. */
public interface Events {
  /** The decision made for a command. */
  void decisionMade(RiskDecision decision);
}
