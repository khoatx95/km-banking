package com.kbi.review.application.port.out;

import com.kbi.review.domain.ReviewCase;

/** The events of review, written into the current transaction. */
public interface Events {
  /** Two people decided the case. */
  void caseDecided(ReviewCase decided);
}
