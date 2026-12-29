package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.port.in.OperatorUseCase;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.domain.Refusal;
import com.kbi.onboarding.domain.RefusedException;
import com.kbi.onboarding.domain.UnknownApplicationException;
import com.kbi.onboarding.domain.Workflow;
import com.kbi.onboarding.domain.WorkflowEngine;
import com.kbi.onboarding.domain.WorkflowEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** The operator actions of manual recovery (PRD-001 FR-010, FR-037). */
public class OperatorService implements OperatorUseCase {
  private final UnitOfWork unitOfWork;
  private final Workflows workflows;
  private final Changes changes;
  private final WorkflowEngine engine;
  private final Clock clock;

  /** Creates the operator service. */
  public OperatorService(
      UnitOfWork unitOfWork,
      Workflows workflows,
      Changes changes,
      WorkflowEngine engine,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.workflows = workflows;
    this.changes = changes;
    this.engine = engine;
    this.clock = clock;
  }

  @Override
  public ApplicationView retry(UUID applicationId, String operator) {
    return act(applicationId, operator, WorkflowEvent.OPERATOR_RETRIED);
  }

  @Override
  public ApplicationView abandon(UUID applicationId, String operator) {
    return act(applicationId, operator, WorkflowEvent.OPERATOR_ABANDONED);
  }

  private ApplicationView act(UUID applicationId, String operator, WorkflowEvent event) {
    return unitOfWork.execute(() -> {
      Workflow workflow =
          workflows.lock(applicationId).orElseThrow(UnknownApplicationException::new);
      Instant now = clock.instant();
      var change =
          engine
              .fire(workflow, event, now)
              .orElseThrow(() -> new RefusedException(Refusal.NOT_ALLOWED_NOW));
      changes.apply(change, operator, now);
      return ApplicationView.of(change.workflow());
    });
  }
}
