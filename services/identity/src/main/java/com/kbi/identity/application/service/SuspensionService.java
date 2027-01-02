package com.kbi.identity.application.service;

import com.kbi.identity.application.model.EarlierStep;
import com.kbi.identity.application.port.in.SuspensionUseCase;
import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.Events;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.StepRequests;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.port.out.Verifications;
import com.kbi.identity.domain.AuditFact;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import com.kbi.identity.domain.SupportReason;
import com.kbi.identity.domain.Suspension;
import com.kbi.identity.domain.SuspensionCause;
import com.kbi.identity.domain.Verification;
import com.kbi.identity.domain.VerificationPurpose;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Suspends the credentials of every open account of a number, and ends none (PRD-005 FR-001). */
public class SuspensionService implements SuspensionUseCase {
  private static final String DONE = "DONE";
  private static final String NO_ACCOUNT = "NO_ACCOUNT";

  private final Ports ports;
  private final Clock clock;

  /** What the service reads, stores and publishes through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Verifications verifications,
      Subjects subjects,
      Suspensions suspensions,
      StepRequests requests,
      OneTimeSecrets secrets,
      Events events,
      AuditTrail audit,
      Signals signals) {}

  /** Creates the service from its collaborators. */
  public SuspensionService(Ports ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  @Override
  public void suspendOwn(UUID verificationId, String requestKey) {
    ports
        .unitOfWork()
        .execute(() -> {
          Verification verification =
              ports
                  .verifications()
                  .lock(verificationId)
                  .filter(found -> found.purpose() == VerificationPurpose.RECOVERY)
                  .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
          // A repeat gets the first response, also after the confirmation no longer counts.
          String fingerprint = ports.secrets().hash("suspension:" + verificationId);
          var earlier = ports.requests().find(verificationId, requestKey);
          if (earlier.isPresent() && !earlier.get().fingerprint().equals(fingerprint)) {
            throw new RefusedException(Refusal.KEY_REUSED);
          }
          if (earlier.isEmpty()) {
            verification.requireProven(clock.instant());
            List<UUID> accounts = accounts(Optional.ofNullable(verification.subjectId()));
            if (accounts.isEmpty()) {
              throw new RefusedException(Refusal.NO_ACCOUNT);
            }
            for (UUID account : accounts) {
              var suspension =
                  new Suspension(account, SuspensionCause.CUSTOMER, "customer", "customer-request");
              add(suspension);
              record(suspension.actor(), suspension.reasonCode(), "credentials-suspended", account);
            }
            ports.requests().keep(verificationId, requestKey, new EarlierStep(fingerprint, DONE));
          }
          return DONE;
        });
  }

  @Override
  public boolean suspendByNumber(String phoneNumber, SupportReason reason, String staff) {
    String number = ports.secrets().hash("number:" + phoneNumber);
    return ports
        .unitOfWork()
        .execute(() -> {
          List<UUID> accounts = accounts(ports.subjects().byNumber(number));
          if (accounts.isEmpty()) {
            // Recorded too, so that a search for customers by trying numbers is seen.
            ports
                .audit()
                .write(
                    new AuditFact(
                        staff,
                        "credentials-suspension-requested",
                        NO_ACCOUNT,
                        List.of(reason.code()),
                        null),
                    null);
            return false;
          }
          for (UUID account : accounts) {
            add(new Suspension(account, SuspensionCause.SUPPORT, staff, reason.code()));
            record(staff, reason.code(), "credentials-suspension-requested", account);
          }
          return true;
        });
  }

  private List<UUID> accounts(Optional<UUID> subject) {
    if (subject.isEmpty()) {
      return List.of();
    }
    ports.subjects().lock(subject.get());
    return ports.suspensions().openAccounts(subject.get());
  }

  /** A suspension of a cause that is already open changes nothing and is not published again. */
  private void add(Suspension suspension) {
    if (ports.suspensions().add(suspension, clock.instant())) {
      ports.events().credentialsSuspended(suspension.applicationId(), suspension.cause());
      ports.signals().suspended(suspension.cause());
    }
  }

  private void record(String actor, String reason, String action, UUID applicationId) {
    ports.audit().write(new AuditFact(actor, action, DONE, List.of(reason), null), applicationId);
  }
}
