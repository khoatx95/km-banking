package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.PendingCode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The codes that wait for the SMS worker. */
public interface CodeQueue {
  /** Takes codes that are not sent and not taken, for a short time. */
  List<PendingCode> claim(Instant now, int limit);

  /** Removes the stored code after it was sent. */
  void sent(UUID verificationId);
}
