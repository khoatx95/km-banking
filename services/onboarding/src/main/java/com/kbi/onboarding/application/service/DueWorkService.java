package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.OpenCommand;
import com.kbi.onboarding.application.port.in.DueWorkUseCase;
import com.kbi.onboarding.application.port.out.Commands;
import com.kbi.onboarding.application.port.out.Timers;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.domain.Change;
import com.kbi.onboarding.domain.TimerKind;
import com.kbi.onboarding.domain.Workflow;
import com.kbi.onboarding.domain.WorkflowEngine;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Applies due timers and sends unanswered commands again, one application in each transaction, so
 * that every instance can run it (PRD-001 FR-005, FR-006, NFR-006).
 */
public class DueWorkService implements DueWorkUseCase {
  /** The most applications of one run; the next run takes what is left. */
  private static final int LIMIT = 1000;

  private static final String SERVICE = "onboarding";

  private final Ports ports;
  private final Changes changes;
  private final WorkflowEngine engine;

  /**
   * The ports of the due work.
   *
   * @param unitOfWork transactions
   * @param workflows the applications
   * @param commands their commands
   * @param timers their timers
   * @param clock the time
   */
  public record Ports(
      UnitOfWork unitOfWork, Workflows workflows, Commands commands, Timers timers, Clock clock) {}

  /** Creates the due work service. */
  public DueWorkService(Ports ports, Changes changes, WorkflowEngine engine) {
    this.ports = ports;
    this.changes = changes;
    this.engine = engine;
  }

  @Override
  public int runDue() {
    Instant now = ports.clock().instant();
    int done = 0;
    while (done < LIMIT && ports.unitOfWork().execute(() -> one(now))) {
      done++;
    }
    return done;
  }

  private boolean one(Instant now) {
    Optional<UUID> claimed = ports.timers().claimDue(now);
    claimed.ifPresent(applicationId -> run(applicationId, now));
    return claimed.isPresent();
  }

  private void run(UUID applicationId, Instant now) {
    Workflow workflow = ports.workflows().lock(applicationId).orElseThrow();
    List<TimerKind> due = ports.timers().due(applicationId, now);
    if (due.isEmpty()) {
      for (OpenCommand command : ports.commands().due(applicationId, now)) {
        changes.sendAgain(workflow, command, now);
      }
      return;
    }
    TimerKind timer = due.get(0);
    ports.timers().cancel(applicationId, timer);
    Optional<Change> change =
        WorkflowEngine.due(workflow.status(), timer)
            .flatMap(event -> engine.fire(workflow, event, now));
    if (change.isPresent()) {
      changes.apply(change.get(), SERVICE, now);
    }
  }
}
