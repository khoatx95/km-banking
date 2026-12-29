package com.kbi.audit.application.service;

import com.kbi.audit.application.port.in.CleanUpUseCase;
import com.kbi.audit.application.port.out.MessageHousekeeping;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** Keeps the inbox for 14 days and published events for 7 (SAD-003). */
public class CleanUpService implements CleanUpUseCase {
  private static final Duration INBOX = Duration.ofDays(14);
  private static final Duration OUTBOX = Duration.ofDays(7);

  private final MessageHousekeeping messages;
  private final Clock clock;

  /** Creates the clean up service from its collaborators. */
  public CleanUpService(MessageHousekeeping messages, Clock clock) {
    this.messages = messages;
    this.clock = clock;
  }

  @Override
  public void cleanUp() {
    Instant now = clock.instant();
    messages.forgetProcessedBefore(now.minus(INBOX));
    messages.forgetPublishedBefore(now.minus(OUTBOX));
  }
}
