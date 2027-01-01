package com.kbi.notification.application.service;

import com.kbi.notification.application.port.in.ReceiptUseCase;
import com.kbi.notification.application.port.out.Messages;
import com.kbi.notification.application.port.out.UnitOfWork;
import com.kbi.notification.domain.Refusal;
import com.kbi.notification.domain.RefusedException;
import java.time.Clock;
import java.util.UUID;

/** Takes what the app tells about push messages. */
public class ReceiptService implements ReceiptUseCase {
  private final UnitOfWork unitOfWork;
  private final Messages messages;
  private final Clock clock;

  /** Creates the service. */
  public ReceiptService(UnitOfWork unitOfWork, Messages messages, Clock clock) {
    this.unitOfWork = unitOfWork;
    this.messages = messages;
    this.clock = clock;
  }

  @Override
  public void received(UUID applicationId, UUID messageId) {
    boolean known =
        unitOfWork.execute(() -> messages.received(applicationId, messageId, clock.instant()));
    if (!known) {
      throw new RefusedException(Refusal.UNKNOWN);
    }
  }

  @Override
  public void pushTarget(UUID applicationId, String deviceToken) {
    unitOfWork.execute(() -> {
      messages.pushTarget(applicationId, deviceToken);
      return true;
    });
  }
}
