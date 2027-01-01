package com.kbi.review.application.port.in;

/** Watching the age of the cases (PRD-001 NFR-009). */
public interface LatenessUseCase {
  /** Measures how many waiting cases are late. */
  void measureLateness();
}
