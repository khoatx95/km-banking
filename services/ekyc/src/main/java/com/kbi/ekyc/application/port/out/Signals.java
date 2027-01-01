package com.kbi.ekyc.application.port.out;

import com.kbi.ekyc.domain.Outcome;

/** The measurements of the service. */
public interface Signals {
  /** A check finished. */
  void checked(Outcome outcome);

  /** A check could not be done, because another service cannot be used. */
  void checkPostponed();

  /** The records of an application were erased. */
  void erased();
}
