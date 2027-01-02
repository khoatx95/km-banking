package com.kbi.notification.application.service;

import com.kbi.notification.application.model.Delivery;
import com.kbi.notification.application.port.in.RecoveryUseCase;
import com.kbi.notification.application.port.out.Inbox;
import com.kbi.notification.application.port.out.Messages;
import com.kbi.notification.application.port.out.Recoveries;
import com.kbi.notification.application.port.out.Signals;
import com.kbi.notification.application.port.out.UnitOfWork;
import com.kbi.notification.domain.MessageKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Plans the messages of suspensions and recoveries, and exchanges the push target when a recovery
 * completes (SAD-005 Messages). Only a message that a channel accepted starts the wait, so one that
 * none accepted is told again each hour.
 */
public class RecoveryService implements RecoveryUseCase {
  private static final String COMPLETED = "COMPLETED";
  private static final List<String> ENDED_WITHOUT = List.of("REJECTED", "EXPIRED", "CANCELLED");
  private static final Duration WAIT_REPEAT = Duration.ofHours(1);
  private static final int BATCH = 20;

  private final UnitOfWork unitOfWork;
  private final Inbox inbox;
  private final Stores stores;
  private final Signals signals;
  private final Clock clock;

  /** The messages and the recoveries they are about. */
  public record Stores(Messages messages, Recoveries recoveries) {}

  /** Creates the service. */
  public RecoveryService(
      UnitOfWork unitOfWork, Inbox inbox, Stores stores, Signals signals, Clock clock) {
    this.unitOfWork = unitOfWork;
    this.inbox = inbox;
    this.stores = stores;
    this.signals = signals;
    this.clock = clock;
  }

  @Override
  public void suspended(Delivery delivery) {
    unitOfWork.execute(() -> {
      boolean first = inbox.firstTime(delivery.eventId());
      if (first) {
        plan(delivery.applicationId(), MessageKind.CREDENTIALS_SUSPENDED, null);
      }
      return first;
    });
  }

  @Override
  public void changed(Delivery delivery, UUID recoveryId, String status) {
    unitOfWork.execute(() -> {
      boolean first = inbox.firstTime(delivery.eventId());
      if (first) {
        apply(delivery, recoveryId, status);
      }
      return first;
    });
  }

  @Override
  public void pushTarget(UUID recoveryId, String deviceToken) {
    unitOfWork.execute(() -> {
      var known = stores.recoveries().keepTarget(recoveryId, deviceToken);
      String status = known.status();
      UUID application = known.applicationId();
      // The new device may tell its target after the replacement: then it applies at once.
      if (status != null && application != null && COMPLETED.equals(status)) {
        stores
            .recoveries()
            .takeTarget(recoveryId)
            .ifPresent(token -> stores.messages().pushTarget(application, token));
      } else if (status != null && ENDED_WITHOUT.contains(status)) {
        stores.recoveries().takeTarget(recoveryId);
      }
      return true;
    });
  }

  @Override
  public void repeatUnreached() {
    int told =
        unitOfWork.execute(() -> {
          Instant before = clock.instant().minus(WAIT_REPEAT);
          var unreached = stores.recoveries().unreached(before, BATCH);
          unreached.forEach(
              wait -> plan(wait.applicationId(), MessageKind.RECOVERY_WAITING, wait.recoveryId()));
          return unreached.size();
        });
    for (int wait = 0; wait < told; wait++) {
      signals.waitUnreached();
    }
  }

  private void apply(Delivery delivery, UUID recoveryId, String status) {
    UUID application = delivery.applicationId();
    var previous = stores.recoveries().moved(recoveryId, application, status, delivery.sequence());
    if (status.equals(previous.orElse(null))) {
      return;
    }
    if (COMPLETED.equals(status)) {
      // Before the message is planned, so that it goes to the new device and none to the old one.
      stores.messages().dropDuePushes(application);
      stores
          .recoveries()
          .takeTarget(recoveryId)
          .ifPresentOrElse(
              token -> stores.messages().pushTarget(application, token),
              () -> stores.messages().forgetPushTarget(application));
    } else if (ENDED_WITHOUT.contains(status)) {
      stores.recoveries().takeTarget(recoveryId);
    }
    MessageKind.ofRecovery(status, previous.orElse(null))
        .ifPresent(kind -> plan(application, kind, recoveryId));
  }

  private void plan(UUID application, MessageKind kind, @Nullable UUID recoveryId) {
    Planner.plan(stores.messages(), application, kind, recoveryId, clock.instant());
  }
}
