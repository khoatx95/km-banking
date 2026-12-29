package com.kbi.onboarding.application.port.out;

import com.kbi.onboarding.domain.Timer;
import com.kbi.onboarding.domain.TimerKind;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The durable timers, one of each kind for an application. */
public interface Timers {
  /** Starts or restarts the timer of the kind. */
  void start(UUID applicationId, Timer timer);

  /** Removes the timer of the kind. */
  void cancel(UUID applicationId, TimerKind kind);

  /** Removes every timer of the application. */
  void cancelAll(UUID applicationId);

  /** The timers of the application that are due. */
  List<TimerKind> due(UUID applicationId, Instant now);

  /**
   * An application with a due timer or a command due to be sent again, locked until the end of the
   * transaction; applications locked by others are passed over.
   */
  Optional<UUID> claimDue(Instant now);
}
