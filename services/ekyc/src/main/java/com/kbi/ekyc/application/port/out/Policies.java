package com.kbi.ekyc.application.port.out;

import com.kbi.ekyc.domain.EkycPolicy;

/** The policy files that the service has run with. */
public interface Policies {
  /**
   * Stores the policy under its version.
   *
   * @return false when the version is known with other content
   */
  boolean register(EkycPolicy policy);
}
