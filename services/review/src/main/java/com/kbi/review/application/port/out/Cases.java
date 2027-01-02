package com.kbi.review.application.port.out;

import com.kbi.review.domain.ReviewCase;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The cases, who holds each, and what was proposed about each. */
public interface Cases {
  /** Stores a new case; refused when its command already has one. */
  void open(ReviewCase opened);

  /** The case. */
  Optional<ReviewCase> find(UUID caseId);

  /** The case, locked until the transaction ends. */
  Optional<ReviewCase> lock(UUID caseId);

  /** The case of the command. */
  Optional<ReviewCase> answering(UUID applicationId, UUID commandId);

  /** The cases of the recovery that wait for a decision, locked. */
  List<ReviewCase> waitingFor(UUID recoveryId);

  /** The cases of the application that still wait, locked. */
  List<ReviewCase> waiting(UUID applicationId);

  /**
   * At most {@code limit} waiting cases, the most urgent and then the oldest first, after the case
   * named.
   */
  List<ReviewCase> queue(@Nullable UUID after, int limit);

  /** How many waiting cases are late at the moment. */
  int late(Instant at);
}
