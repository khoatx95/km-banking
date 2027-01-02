package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.StartRequest;
import com.kbi.onboarding.application.model.Started;
import com.kbi.onboarding.application.port.in.StartUseCase;
import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.Fingerprints;
import com.kbi.onboarding.application.port.out.IdentityGateway;
import com.kbi.onboarding.application.port.out.PhoneProofs;
import com.kbi.onboarding.application.port.out.Signals;
import com.kbi.onboarding.application.port.out.Timers;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.domain.AuditFact;
import com.kbi.onboarding.domain.Refusal;
import com.kbi.onboarding.domain.RefusedException;
import com.kbi.onboarding.domain.Timer;
import com.kbi.onboarding.domain.TimerKind;
import com.kbi.onboarding.domain.TransitionTable;
import com.kbi.onboarding.domain.Workflow;
import com.kbi.onboarding.domain.WorkflowEngine;
import com.kbi.onboarding.domain.WorkflowEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Starts applications: one open application for each verified phone number, bound to one device
 * (PRD-001 FR-001, SAD-001 Another device). A phone verification starts one application (DEC-043).
 */
public class StartService implements StartUseCase {
  private static final String CUSTOMER = "customer";

  private final Ports ports;
  private final Changes changes;
  private final Keyed keyed;
  private final WorkflowEngine engine;
  private final Flags flags;

  /**
   * The ports of the start.
   *
   * @param unitOfWork transactions
   * @param workflows the applications
   * @param timers their timers
   * @param identity the identity service
   * @param proofs the used phone verifications
   * @param fingerprints digests
   * @param audit audit entries
   * @param signals counters
   * @param clock the time
   */
  public record Ports(
      UnitOfWork unitOfWork,
      Workflows workflows,
      Timers timers,
      IdentityGateway identity,
      PhoneProofs proofs,
      Fingerprints fingerprints,
      AuditTrail audit,
      Signals signals,
      Clock clock) {}

  /**
   * The feature flags of a start.
   *
   * @param open whether new applications are accepted
   * @param termsAcceptance whether they start with the workflow that asks to accept the terms
   */
  public record Flags(boolean open, boolean termsAcceptance) {}

  /** Creates the start service. */
  public StartService(
      Ports ports, Changes changes, Keyed keyed, WorkflowEngine engine, Flags flags) {
    this.ports = ports;
    this.changes = changes;
    this.keyed = keyed;
    this.engine = engine;
    this.flags = flags;
  }

  @Override
  public Started start(StartRequest request) {
    UUID subject = ports.identity().subjectOf(request.verificationId());
    String device = ports.fingerprints().of(request.deviceKey());
    Optional<Started> settled = ports.unitOfWork().execute(() -> settled(request, subject, device));
    if (settled.isPresent()) {
      return settled.get();
    }
    UUID applicationId = UUID.randomUUID();
    // Bound before the application exists, so that no application is left without its device.
    ports.identity().bindDevice(applicationId, subject, request.deviceKey());
    return ports.unitOfWork().execute(() -> begin(request, subject, device, applicationId));
  }

  /** The answer that needs no new binding, or a refusal; empty when an application is due. */
  private Optional<Started> settled(StartRequest request, UUID subject, String device) {
    Optional<ApplicationView> earlier = keyed.earlier(subject, request.key(), content(request));
    if (earlier.isPresent()) {
      return Optional.of(new Started(earlier.get(), false));
    }
    Optional<Workflow> existing = ports.workflows().lockOpen(subject);
    if (existing.filter(found -> bound(found, device)).isPresent()) {
      return Optional.of(new Started(ApplicationView.of(existing.get()), false));
    }
    refuseUnlessDue(request, existing);
    return Optional.empty();
  }

  private void refuseUnlessDue(StartRequest request, Optional<Workflow> existing) {
    if (existing.isPresent() && !request.replaceOpenApplication()) {
      // Only that an application is open: no ID, status or data for another device.
      throw new RefusedException(Refusal.APPLICATION_OPEN);
    }
    if (ports.proofs().spent(request.verificationId())) {
      // A used verification ID must not work as a second code (DEC-043).
      throw new RefusedException(Refusal.PHONE_NOT_VERIFIED);
    }
    if (!flags.open()) {
      throw new RefusedException(Refusal.NEW_APPLICATIONS_OFF);
    }
  }

  private Started begin(StartRequest request, UUID subject, String device, UUID applicationId) {
    Optional<Started> settled = settled(request, subject, device);
    if (settled.isPresent()) {
      return settled.get();
    }
    Instant now = ports.clock().instant();
    ports.workflows().lockOpen(subject).ifPresent(found -> cancel(found, now));
    return create(request, subject, device, applicationId, now);
  }

  private static boolean bound(Workflow workflow, String device) {
    return workflow.identity().deviceThumbprint().equals(device);
  }

  private static String content(StartRequest request) {
    return request.deviceKey() + " " + request.replaceOpenApplication();
  }

  private Started create(
      StartRequest request, UUID subject, String device, UUID applicationId, Instant now) {
    int version =
        flags.termsAcceptance() ? TransitionTable.TERMS_ACCEPTANCE : TransitionTable.FIRST;
    Workflow created =
        Workflow.start(new Workflow.Identity(applicationId, subject, device, version));
    ports.workflows().add(created, now);
    ports.proofs().spend(request.verificationId(), applicationId);
    ports.timers().start(applicationId, Timer.from(TimerKind.DRAFT_EXPIRY, now));
    ports.signals().started();
    ApplicationView view =
        keyed.keep(subject, request.key(), content(request), ApplicationView.of(created));
    ports.audit().write(AuditFact.done(CUSTOMER, "application-created"), applicationId);
    return new Started(view, true);
  }

  private void cancel(Workflow found, Instant now) {
    var change =
        engine
            .fire(found, WorkflowEvent.CUSTOMER_CANCELLED, now)
            .orElseThrow(() -> new RefusedException(Refusal.NOT_ALLOWED_NOW));
    changes.apply(change, CUSTOMER, now);
  }
}
