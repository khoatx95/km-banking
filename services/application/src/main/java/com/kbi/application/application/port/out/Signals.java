package com.kbi.application.application.port.out;

import com.kbi.application.domain.DataSource;

/** Counts of what the service did. */
public interface Signals {
  /** A version of customer data was added. */
  void versionAdded(DataSource source);

  /** An application was erased. */
  void erased();
}
