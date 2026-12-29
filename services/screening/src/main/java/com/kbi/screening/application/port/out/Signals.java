package com.kbi.screening.application.port.out;

import com.kbi.screening.domain.Outcome;

/** The measurements of the service. */
public interface Signals {
  /** A screening finished. */
  void screened(Outcome outcome);

  /** A screening could not be done, because another service cannot be used. */
  void screeningPostponed();

  /** The records of an application were erased. */
  void erased();
}
