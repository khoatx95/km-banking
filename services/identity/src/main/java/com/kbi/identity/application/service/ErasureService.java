package com.kbi.identity.application.service;

import com.kbi.identity.application.port.in.EraseExpiredUseCase;
import com.kbi.identity.application.port.out.ApplicationRecords;
import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.RecoveryErasures;
import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.application.port.out.RetentionRepository;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.AuditFact;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

/** Erases ended applications, one transaction each, and records each erasure. */
public class ErasureService implements EraseExpiredUseCase {
  private static final int BATCH = 200;

  private final UnitOfWork unitOfWork;
  private final ApplicationRecords records;
  private final RetentionRepository retention;
  private final AuditTrail audit;
  private final Signals signals;
  private final Clock clock;
  private final Recoveries recoveries;

  /** The expired and cancelled recoveries, which end earlier than their application. */
  public record Recoveries(RecoveryErasures erasures, RecoverySignals signals) {}

  /** Creates the erasure service from its collaborators. */
  public ErasureService(
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals,
      Clock clock,
      Recoveries recoveries) {
    this.unitOfWork = unitOfWork;
    this.records = records;
    this.retention = retention;
    this.audit = audit;
    this.signals = signals;
    this.clock = clock;
    this.recoveries = recoveries;
  }

  @Override
  public int eraseExpired() {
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
    eraseRecoveries();
    return erased;
  }

  @Override
  public void measureOverdue() {
    recoveries.signals().overdue(unitOfWork.execute(() -> recoveries.erasures().overdue()));
  }

  private void eraseRecoveries() {
    for (UUID recoveryId : unitOfWork.execute(() -> recoveries.erasures().due(BATCH))) {
      // A hold that was placed since the list was read keeps the recovery.
      unitOfWork.execute(() -> {
        if (recoveries.erasures().erase(recoveryId)) {
          audit.write(
              new AuditFact(
                  "identity", "recovery-erased", "COMPLETED", List.of(), recoveryId.toString()),
              null);
        }
        return true;
      });
    }
  }

  private boolean erase(UUID applicationId) {
    boolean done =
        unitOfWork.execute(() -> {
          records.lock(applicationId);
          if (!retention.erase(applicationId)) {
            return false;
          }
          audit.write(AuditFact.done("identity", "application-erased"), applicationId);
          return true;
        });
    if (done) {
      signals.erased();
    }
    return done;
  }
}
