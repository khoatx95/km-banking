package com.kbi.notification.application.service;

import com.kbi.notification.application.port.in.EraseExpiredUseCase;
import com.kbi.notification.application.port.out.AuditTrail;
import com.kbi.notification.application.port.out.RetentionRepository;
import com.kbi.notification.application.port.out.Signals;
import com.kbi.notification.application.port.out.UnitOfWork;
import com.kbi.notification.domain.AuditFact;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

/** Erases ended applications, one transaction each, and records each erasure. */
public class ErasureService implements EraseExpiredUseCase {
  private static final int BATCH = 200;

  private final UnitOfWork unitOfWork;
  private final RetentionRepository retention;
  private final AuditTrail audit;
  private final Signals signals;
  private final Clock clock;

  /** Creates the erasure service from its collaborators. */
  public ErasureService(
      UnitOfWork unitOfWork,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.retention = retention;
    this.audit = audit;
    this.signals = signals;
    this.clock = clock;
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
    return erased;
  }

  private boolean erase(UUID applicationId) {
    boolean done =
        unitOfWork.execute(() -> {
          if (!retention.erase(applicationId)) {
            return false;
          }
          audit.write(AuditFact.done("notification", "application-erased"), applicationId);
          return true;
        });
    if (done) {
      signals.erased();
    }
    return done;
  }
}
