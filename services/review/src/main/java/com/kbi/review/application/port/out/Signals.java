package com.kbi.review.application.port.out;

import com.kbi.review.domain.Outcome;

/** The measurements of the service. */
public interface Signals {
  /** A case was opened. */
  void opened();

  /** A case was decided; {@code inTime} says whether within 8 working hours (NFR-009). */
  void decided(Outcome outcome, boolean inTime);

  /** A value or an image was opened. */
  void valueOpened();

  /** How many waiting cases are late now. */
  void late(int cases);

  /** No case could be opened, because another service cannot be used. */
  void casePostponed();

  /** The records of an application were erased. */
  void erased();
}
