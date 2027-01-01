package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.Answer;
import com.kbi.onboarding.application.model.Delivery;
import com.kbi.onboarding.application.model.OpenCommand;
import com.kbi.onboarding.application.port.in.ResultUseCase;
import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.Commands;
import com.kbi.onboarding.application.port.out.Inbox;
import com.kbi.onboarding.application.port.out.Signals;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.domain.AuditFact;
import com.kbi.onboarding.domain.Change;
import com.kbi.onboarding.domain.Workflow;
import com.kbi.onboarding.domain.WorkflowEngine;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Applies the results: only the answer to the open command of its step counts; a duplicate, late or
 * unexpected one is recorded and changes nothing (PRD-001 FR-007).
 */
public class ResultService implements ResultUseCase {
  private final Ports ports;
  private final Changes changes;
  private final WorkflowEngine engine;

  /**
   * The ports of a result.
   *
   * @param unitOfWork transactions
   * @param inbox the events already processed
   * @param workflows the applications
   * @param commands their commands
   * @param audit audit entries
   * @param signals counters
   * @param clock the time
   */
  public record Ports(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Workflows workflows,
      Commands commands,
      AuditTrail audit,
      Signals signals,
      Clock clock) {}

  /** Creates the result service. */
  public ResultService(Ports ports, Changes changes, WorkflowEngine engine) {
    this.ports = ports;
    this.changes = changes;
    this.engine = engine;
  }

  @Override
  public void receive(Delivery delivery, Answer answer) {
    ports
        .unitOfWork()
        .execute(() -> {
          boolean first = ports.inbox().firstTime(delivery.eventId());
          if (first) {
            apply(delivery, answer);
          }
          return first;
        });
  }

  /** Applies the answer in the current transaction. */
  void apply(Delivery delivery, Answer answer) {
    Optional<Workflow> found = ports.workflows().lock(delivery.applicationId());
    if (found.isEmpty()) {
      return;
    }
    Workflow workflow = found.get();
    Instant now = ports.clock().instant();
    String service = answer.result().step().resultTopic().split("\\.", 2)[0];
    String event = answer.result().step().code() + "-result";
    Optional<OpenCommand> command =
        ports
            .commands()
            .open(workflow.id(), answer.commandId())
            .filter(open -> open.step() == answer.result().step());
    if (command.isEmpty()) {
      changes.ignore(workflow, event, "no-open-command", service, now);
      return;
    }
    Change change = engine.answer(workflow, answer.result(), now);
    String ignored = change.ignored();
    if (ignored != null) {
      changes.ignore(workflow, event, ignored, service, now);
      return;
    }
    changes.apply(change, service, now);
    ports
        .signals()
        .answered(answer.result().step(), Duration.between(command.get().openedAt(), now));
    ports
        .audit()
        .write(
            new AuditFact(
                service,
                "result-recorded",
                answer.result().outcome(),
                answer.reasonCodes(),
                answer.commandId().toString()),
            workflow.id());
  }
}
