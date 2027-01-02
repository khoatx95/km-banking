package com.kbi.ekyc.application.port.out;

import com.kbi.ekyc.domain.EkycCheck;

/** The events of the eKYC check. */
public interface Events {
  /** The result of a check, as the answer to its command. */
  void checkCompleted(EkycCheck check);

  /** The result of the check of a recovery, as the answer to its command. */
  void recoveryChecked(EkycCheck check);
}
