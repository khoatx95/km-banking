package com.kbi.risk.application.port.out;

import com.kbi.risk.domain.Outcome;

/** The measurements of the service. */
public interface Signals {
  /** A decision was made. */
  void decided(Outcome outcome);

  /** No decision could be made, because another service cannot be used. */
  void decisionPostponed();

  /** The records of an application were erased. */
  void erased();
}
