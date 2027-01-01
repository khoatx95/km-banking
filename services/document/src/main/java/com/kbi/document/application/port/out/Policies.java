package com.kbi.document.application.port.out;

import com.kbi.document.domain.Terms;

/** The versions of the terms that the service has run with. */
public interface Policies {
  /**
   * Stores the terms under their version.
   *
   * @return false when the version is known with other content
   */
  boolean register(Terms terms);
}
