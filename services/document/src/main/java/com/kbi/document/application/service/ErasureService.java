package com.kbi.document.application.service;

import com.kbi.document.application.model.DueRecovery;
import com.kbi.document.application.port.in.EraseExpiredUseCase;
import com.kbi.document.application.port.out.ApplicationRecords;
import com.kbi.document.application.port.out.AuditTrail;
import com.kbi.document.application.port.out.RecoveryRecords;
import com.kbi.document.application.port.out.RetentionRepository;
import com.kbi.document.application.port.out.Signals;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.AuditFact;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** Erases ended applications and recoveries, one transaction each, and records each erasure. */
public class ErasureService implements EraseExpiredUseCase {
  private static final int BATCH = 200;
  private static final Duration OVERDUE_AFTER = Duration.ofHours(24);

  private final UnitOfWork unitOfWork;
  private final ApplicationRecords records;
  private final RetentionRepository retention;
  private final RecoveryRecords recoveries;
  private final AuditTrail audit;
  private final Signals signals;
  private final Clock clock;

  /** Creates the erasure service from its collaborators. */
  public ErasureService(
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      RetentionRepository retention,
      RecoveryRecords recoveries,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.records = records;
    this.retention = retention;
    this.recoveries = recoveries;
    this.audit = audit;
    this.signals = signals;
    this.clock = clock;
  }

  @Override
  public void measureOverdue() {
    signals.recoveriesOverdue(
        unitOfWork.execute(() -> recoveries.overdue(clock.instant().minus(OVERDUE_AFTER))));
  }

  @Override
  public int eraseExpired() {
    eraseRecoveries();
    int erased = 0;
    List<UUID> due;
    int now;
    do {
      due = unitOfWork.execute(() -> retention.due(clock.instant(), BATCH));
      now = 0;
      for (UUID applicationId : due) {
        if (erase(applicationId)) {
          now++;
        }
      }
      erased += now;
      // A batch in which nothing could be erased would come back unchanged.
    } while (due.size() == BATCH && now > 0);
    return erased;
  }

  private void eraseRecoveries() {
    List<DueRecovery> due;
    int now;
    do {
      due = unitOfWork.execute(() -> recoveries.due(clock.instant(), BATCH));
      now = 0;
      for (DueRecovery recovery : due) {
        if (erase(recovery)) {
          now++;
        }
      }
    } while (due.size() == BATCH && now > 0);
  }

  private boolean erase(DueRecovery recovery) {
    boolean done =
        unitOfWork.execute(() -> {
          records.lock(recovery.applicationId());
          if (!recoveries.erase(recovery.recoveryId())) {
            return false;
          }
          audit.write(
              new AuditFact(
                  "document",
                  "recovery-erased",
                  "COMPLETED",
                  List.of(),
                  recovery.recoveryId().toString()),
              recovery.applicationId());
          return true;
        });
    if (done) {
      signals.recoveryErased();
    }
    return done;
  }

  private boolean erase(UUID applicationId) {
    boolean done =
        unitOfWork.execute(() -> {
          records.lock(applicationId);
          if (!retention.erase(applicationId)) {
            return false;
          }
          audit.write(AuditFact.done("document", "application-erased"), applicationId);
          return true;
        });
    if (done) {
      signals.erased();
    }
    return done;
  }
}
