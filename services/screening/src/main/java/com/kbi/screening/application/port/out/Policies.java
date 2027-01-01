package com.kbi.screening.application.port.out;

import com.kbi.screening.domain.ScreeningPolicy;

/** The policy files that the service has run with. */
public interface Policies {
  /**
   * Stores the policy under its version.
   *
   * @return false when the version is known with other content
   */
  boolean register(ScreeningPolicy policy);
}
