package com.kbi.notification.application.service;

import com.kbi.notification.application.model.Delivery;
import com.kbi.notification.application.port.in.StatusUseCase;
import com.kbi.notification.application.port.out.Inbox;
import com.kbi.notification.application.port.out.Messages;
import com.kbi.notification.application.port.out.RetentionRepository;
import com.kbi.notification.application.port.out.UnitOfWork;
import com.kbi.notification.domain.MessageKind;
import com.kbi.notification.domain.Retention;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** Plans the messages of a change; the dispatcher sends them, so a failure stops nothing. */
public class StatusService implements StatusUseCase {
  private final UnitOfWork unitOfWork;
  private final Inbox inbox;
  private final Messages messages;
  private final RetentionRepository retention;
  private final Clock clock;

  /** Creates the service. */
  public StatusService(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Messages messages,
      RetentionRepository retention,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.inbox = inbox;
    this.messages = messages;
    this.retention = retention;
    this.clock = clock;
  }

  @Override
  public void changed(Delivery delivery, String status, boolean decided, Instant at) {
    unitOfWork.execute(() -> {
      boolean first = inbox.firstTime(delivery.eventId());
      if (first) {
        apply(delivery, status, decided, at);
      }
      return first;
    });
  }

  private void apply(Delivery delivery, String status, boolean decided, Instant at) {
    UUID application = delivery.applicationId();
    retention.statusApplied(
        application, Retention.endOf(status, decided, at).orElse(null), delivery.sequence());
    var previous = messages.moved(application, status, delivery.sequence());
    MessageKind.of(status, previous.orElse(null))
        .ifPresent(kind -> Planner.plan(messages, application, kind, null, clock.instant()));
  }
}
