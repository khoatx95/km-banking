package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Recovery;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Events of the recoveries, written to the outbox in the transaction of their change. */
public interface RecoveryEvents {
  /** Tells the new status. */
  void statusChanged(Recovery recovery);

  /** Asks ekyc to check the captures. */
  void checkRequested(Recovery recovery, UUID commandId);

  /** Asks review to let two people decide. */
  void reviewRequested(Recovery recovery, UUID commandId, UUID checkId, List<String> reasons);

  /** Tells that the credentials were replaced, when and why. */
  void credentialsReplaced(Recovery recovery, String reasonCode, Instant at);
}
