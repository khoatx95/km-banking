package com.kbi.identity.application.service;

import com.kbi.identity.application.port.in.SupportObjectionUseCase;
import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryCommands;
import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.AuditFact;
import com.kbi.identity.domain.Objection;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryEvent;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.RecoveryWork;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Objections of the old device and of support (PRD-005 FR-017). */
public class ObjectionService implements SupportObjectionUseCase {
  private static final String REQUESTED = "recovery-objection-requested";

  private final Ports ports;
  private final RecoveryChanges changes;
  private final Clock clock;

  /** What an objection reads and writes. */
  public record Ports(
      UnitOfWork unitOfWork,
      Found found,
      RecoveryCommands commands,
      RecoveryTimers timers,
      AuditTrail audit,
      RecoverySignals signals) {}

  /** The recovery of a number. */
  public record Found(
      Subjects subjects, Suspensions accounts, Recoveries recoveries, OneTimeSecrets secrets) {}

  /** Creates it from its collaborators. */
  public ObjectionService(Ports ports, RecoveryChanges changes, Clock clock) {
    this.ports = ports;
    this.changes = changes;
    this.clock = clock;
  }

  @Override
  public boolean objectByNumber(String phoneNumber, String staff) {
    String number = ports.found().secrets().hash("number:" + phoneNumber);
    return ports
        .unitOfWork()
        .execute(() -> {
          Optional<UUID> subject = ports.found().subjects().byNumber(number);
          subject.ifPresent(ports.found().subjects()::lock);
          List<UUID> accounts =
              subject.map(ports.found().accounts()::openAccounts).orElseGet(List::of);
          if (accounts.isEmpty()) {
            // Recorded too, so that a search for customers by trying numbers is seen.
            ports
                .audit()
                .write(new AuditFact(staff, REQUESTED, "NO_ACCOUNT", List.of(), null), null);
            return false;
          }
          Optional<Recovery> open = ports.found().recoveries().openOf(subject.orElseThrow());
          open.ifPresent(recovery -> record(recovery, Objection.Source.SUPPORT, staff));
          for (UUID account : accounts) {
            ports
                .audit()
                .write(
                    new AuditFact(
                        staff,
                        REQUESTED,
                        open.isPresent() ? "DONE" : "NO_RECOVERY",
                        List.of(),
                        null),
                    account);
          }
          return true;
        });
  }

  /** Records the first objection of a recovery whose customer is locked; later ones do nothing. */
  void record(Recovery recovery, Objection.Source source, @Nullable String staff) {
    String actor = staff == null ? "customer" : staff;
    if (recovery.objection() != null) {
      changes.audit(recovery, actor, "recovery-objection", "IGNORED", List.of(source.name()));
      return;
    }
    Instant now = clock.instant();
    boolean waiting = recovery.status() == RecoveryStatus.WAITING;
    Recovery objected = recovery.objected(new Objection(source, now, waiting, staff));
    ports.found().recoveries().save(objected);
    changes.audit(objected, actor, "recovery-objection", "RECORDED", List.of(source.name()));
    ports.signals().objected(source);
    switch (objected.status()) {
      case WAITING -> changes.apply(objected, RecoveryEvent.OBJECTION_RECEIVED, actor, now);
      case IN_REVIEW -> {
        // Two people decide again, with the objection in view: the earlier case is closed.
        ports.commands().close(objected.id(), RecoveryWork.Step.REVIEW);
        ports.timers().cancel(objected.id(), RecoveryWork.TimerKind.REPLACEMENT);
        changes.send(objected, RecoveryWork.Step.REVIEW, now);
      }
      case CHECKING -> {
        if (ports.timers().running(objected.id(), RecoveryWork.TimerKind.REPLACEMENT)) {
          ports.timers().cancel(objected.id(), RecoveryWork.TimerKind.REPLACEMENT);
          changes.settle(objected, actor, now);
        }
      }
      default -> {
        // It counts when the checks end.
      }
    }
  }
}
