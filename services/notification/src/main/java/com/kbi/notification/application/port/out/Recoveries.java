package com.kbi.notification.application.port.out;

import com.kbi.notification.application.model.KnownRecovery;
import com.kbi.notification.application.model.UnreachedWait;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The recoveries that messages are about. */
public interface Recoveries {
  /**
   * Stores the status as the newest of the recovery and returns the one before, if any; a sequence
   * that is not newer changes nothing and returns the given status.
   */
  Optional<String> moved(UUID recoveryId, UUID applicationId, String status, long sequence);

  /** Keeps the push target of the new device and returns what is known of the recovery. */
  KnownRecovery keepTarget(UUID recoveryId, String deviceToken);

  /** Returns and forgets the push target of the new device. */
  Optional<String> takeTarget(UUID recoveryId);

  /**
   * Recoveries that wait, whose last message about the wait is older than the time given, has no
   * try left and that no channel accepted.
   */
  List<UnreachedWait> unreached(Instant toldBefore, int most);
}
