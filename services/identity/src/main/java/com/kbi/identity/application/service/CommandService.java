package com.kbi.identity.application.service;

import com.kbi.identity.application.model.Delivery;
import com.kbi.identity.application.model.OwnerCheck;
import com.kbi.identity.application.port.in.CommandUseCase;
import com.kbi.identity.application.port.out.Inbox;
import com.kbi.identity.application.port.out.UnitOfWork;
import java.time.Instant;
import java.util.UUID;

/**
 * The commands and statuses of onboarding, each event once. Other services are called outside the
 * transaction; a repeated command publishes the stored result again.
 */
public class CommandService implements CommandUseCase {
  private final UnitOfWork unitOfWork;
  private final Inbox inbox;
  private final CommandEffects effects;
  private final OwnerCheckService owners;

  /** Creates the command service from its collaborators. */
  public CommandService(
      UnitOfWork unitOfWork, Inbox inbox, CommandEffects effects, OwnerCheckService owners) {
    this.unitOfWork = unitOfWork;
    this.inbox = inbox;
    this.effects = effects;
    this.owners = owners;
  }

  @Override
  public void checkPhoneOwner(Delivery delivery, UUID commandId) {
    OwnerCheck check = owners.check(delivery.applicationId(), commandId);
    once(delivery, () -> effects.ownerChecked(delivery.applicationId(), check));
  }

  @Override
  public void disableCredential(Delivery delivery, UUID commandId) {
    once(delivery, () -> effects.disable(delivery.applicationId(), commandId));
  }

  @Override
  public void statusChanged(Delivery delivery, String status, boolean decided, Instant at) {
    once(delivery, () -> effects.status(delivery, status, decided, at));
  }

  private void once(Delivery delivery, Runnable effect) {
    unitOfWork.execute(() -> {
      boolean first = inbox.firstTime(delivery.eventId());
      if (first) {
        effect.run();
      }
      return first;
    });
  }
}
