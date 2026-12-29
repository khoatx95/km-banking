package com.kbi.screening.application.port.in;

import com.kbi.screening.domain.Screening;
import java.util.UUID;

/** The details of a check, for the risk rules and reviewers. */
public interface CheckDetailsUseCase {
  /** The screening with the check ID. */
  Screening check(UUID checkId);
}
