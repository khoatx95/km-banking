package com.kbi.risk.application.port.out;

import com.kbi.risk.domain.RiskPolicy;

/** The policy files that the service has run with. */
public interface Policies {
  /**
   * Stores the policy under its version.
   *
   * @return false when the version is known with other content
   */
  boolean register(RiskPolicy policy);
}
