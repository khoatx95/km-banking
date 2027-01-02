package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryEvent;
import com.kbi.identity.domain.RecoveryStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The recoveries and their history. */
public interface Recoveries {
  /** The recovery, if it exists. */
  Optional<Recovery> find(UUID recoveryId);

  /** The recovery of the customer that has not ended; at most one exists. */
  Optional<Recovery> openOf(UUID subjectId);

  /** Whether the phone verification has started a recovery already. */
  boolean startedBy(UUID verificationId);

  /** Stores a new recovery with the verification that started it. */
  void add(Recovery recovery, UUID verificationId);

  /** Stores what changed. */
  void save(Recovery recovery);

  /** Ended recoveries of the customer that did not complete, since the given moment. */
  int unfinishedSince(UUID subjectId, Instant since);

  /** Adds to the history; without a next status the event had no effect. */
  void history(Recovery before, RecoveryEvent event, @Nullable RecoveryStatus to, Instant at);
}
