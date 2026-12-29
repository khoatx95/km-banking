package com.kbi.ekyc.application.port.in;

import com.kbi.ekyc.domain.EkycCheck;
import java.util.UUID;

/** The details of a check, for the risk rules and reviewers. */
public interface CheckDetailsUseCase {
  /** The check with the check ID. */
  EkycCheck check(UUID checkId);
}
