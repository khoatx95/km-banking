package com.kbi.onboarding.application.port.out;

import com.kbi.onboarding.domain.ApplicationStatus;
import com.kbi.onboarding.domain.Transition;
import com.kbi.onboarding.domain.Workflow;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The applications and the history of their transitions. */
public interface Workflows {
  /** The application, without locking it. */
  Optional<Workflow> find(UUID applicationId);

  /** The application, locked until the end of the transaction. */
  Optional<Workflow> lock(UUID applicationId);

  /** The open application of the subject, locked. */
  Optional<Workflow> lockOpen(UUID subjectId);

  /** Adds a new application. */
  void add(Workflow workflow, Instant now);

  /** Writes what changed. */
  void save(Workflow workflow, Instant now);

  /** How many applications have been in the status since before the time. */
  long inStatusSince(ApplicationStatus status, Instant before);

  /** Records a change of status. */
  void moved(UUID applicationId, Transition transition, Instant now);

  /** Records an event that changed nothing, and why. */
  void ignored(Workflow workflow, String event, String why, Instant now);
}
