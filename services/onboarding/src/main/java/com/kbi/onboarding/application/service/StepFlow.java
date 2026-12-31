package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.StepRequest;
import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.TermsAcceptances;
import com.kbi.onboarding.application.port.out.Timers;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.domain.ApplicationStatus;
import com.kbi.onboarding.domain.AuditFact;
import com.kbi.onboarding.domain.Change;
import com.kbi.onboarding.domain.Refusal;
import com.kbi.onboarding.domain.RefusedException;
import com.kbi.onboarding.domain.Terms;
import com.kbi.onboarding.domain.Timer;
import com.kbi.onboarding.domain.TimerKind;
import com.kbi.onboarding.domain.UnknownApplicationException;
import com.kbi.onboarding.domain.Workflow;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/** How every customer step runs: once for its key, on a locked application. */
public class StepFlow {
  private static final String CUSTOMER = "customer";

  private final Ports ports;
  private final Changes changes;
  private final Keyed keyed;

  /**
   * The ports of a step.
   *
   * @param unitOfWork transactions
   * @param workflows the applications
   * @param timers their timers
   * @param audit audit entries
   * @param clock the time
   * @param acceptances the accepted terms
   */
  public record Ports(
      UnitOfWork unitOfWork,
      Workflows workflows,
      Timers timers,
      AuditTrail audit,
      Clock clock,
      TermsAcceptances acceptances) {}

  /** Creates the flow of customer steps. */
  public StepFlow(Ports ports, Changes changes, Keyed keyed) {
    this.ports = ports;
    this.changes = changes;
    this.keyed = keyed;
  }

  ApplicationView view(UUID applicationId) {
    return ApplicationView.of(workflow(applicationId));
  }

  Workflow workflow(UUID applicationId) {
    return ports
        .unitOfWork()
        .execute(() ->
            ports.workflows().find(applicationId).orElseThrow(UnknownApplicationException::new));
  }

  /** The acceptance of the terms: recorded, sent on and audited in one transaction. */
  ApplicationView acceptance(StepRequest request, Function<Workflow, Optional<Change>> acceptance) {
    return ports
        .unitOfWork()
        .execute(() -> {
          Workflow workflow = locked(request.applicationId());
          Optional<ApplicationView> first = earlier(request, "terms");
          if (first.isPresent()) {
            return first.get();
          }
          Change change =
              acceptance
                  .apply(workflow)
                  .orElseThrow(() -> new RefusedException(Refusal.NOT_ALLOWED_NOW));
          Instant now = ports.clock().instant();
          Workflow after = change.workflow();
          ports.acceptances().add(after, now);
          ApplicationView view = keep(request, "terms", ApplicationView.of(after));
          changes.apply(change, CUSTOMER, now);
          Terms seen = Objects.requireNonNull(after.accepted(), "accepted terms");
          ports
              .audit()
              .write(
                  new AuditFact(
                      CUSTOMER,
                      "terms-accepted",
                      "COMPLETED",
                      List.of(seen.version()),
                      seen.digest()),
                  after.id());
          return view;
        });
  }

  /**
   * A step of a draft that another service records first: the call carries a key derived from the
   * key of the step, so that a repeat has no further effect there.
   */
  ApplicationView draftStep(
      StepRequest request,
      String name,
      Consumer<String> downstream,
      UnaryOperator<Workflow> effect) {
    Optional<ApplicationView> earlier =
        ports
            .unitOfWork()
            .execute(() -> {
              Optional<ApplicationView> first = earlier(request, name);
              if (first.isEmpty()) {
                requireDraft(ports.workflows().find(request.applicationId()));
              }
              return first;
            });
    if (earlier.isPresent()) {
      return earlier.get();
    }
    downstream.accept(keyed.downstream(request.applicationId(), request.key()));
    return ports.unitOfWork().execute(() -> record(request, name, effect));
  }

  /** A step that changes the status by itself. */
  ApplicationView transition(
      StepRequest request, BiFunction<Workflow, Instant, Optional<Change>> event) {
    return ports
        .unitOfWork()
        .execute(() -> {
          Workflow workflow = locked(request.applicationId());
          Optional<ApplicationView> first = earlier(request, "status");
          if (first.isPresent()) {
            return first.get();
          }
          Instant now = ports.clock().instant();
          Change change =
              event
                  .apply(workflow, now)
                  .orElseThrow(() -> new RefusedException(Refusal.NOT_ALLOWED_NOW));
          ApplicationView view = keep(request, "status", ApplicationView.of(change.workflow()));
          changes.apply(change, CUSTOMER, now);
          return view;
        });
  }

  private ApplicationView record(StepRequest request, String name, UnaryOperator<Workflow> effect) {
    Workflow workflow = locked(request.applicationId());
    Optional<ApplicationView> first = earlier(request, name);
    if (first.isPresent()) {
      return first.get();
    }
    requireDraft(Optional.of(workflow));
    Instant now = ports.clock().instant();
    Workflow after = effect.apply(workflow);
    ports.workflows().save(after, now);
    // Any activity starts the 30 days of a draft again (FR-005).
    ports.timers().start(after.id(), Timer.from(TimerKind.DRAFT_EXPIRY, now));
    ApplicationView view = keep(request, name, ApplicationView.of(after));
    ports
        .audit()
        .write(
            new AuditFact(CUSTOMER, "step-accepted", "COMPLETED", List.of(name), null), after.id());
    return view;
  }

  private Optional<ApplicationView> earlier(StepRequest request, String name) {
    return keyed.earlier(request.applicationId(), request.key(), name + " " + request.content());
  }

  private ApplicationView keep(StepRequest request, String name, ApplicationView view) {
    return keyed.keep(request.applicationId(), request.key(), name + " " + request.content(), view);
  }

  private Workflow locked(UUID applicationId) {
    return ports.workflows().lock(applicationId).orElseThrow(UnknownApplicationException::new);
  }

  private static void requireDraft(Optional<Workflow> workflow) {
    if (workflow.orElseThrow(UnknownApplicationException::new).status()
        != ApplicationStatus.DRAFT) {
      throw new RefusedException(Refusal.NOT_ALLOWED_NOW);
    }
  }
}
