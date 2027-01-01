package com.kbi.provisioning.application.service;

import com.kbi.provisioning.application.model.Delivery;
import com.kbi.provisioning.application.port.in.EvidenceUseCase;
import com.kbi.provisioning.application.port.out.Inbox;
import com.kbi.provisioning.application.port.out.Proofs;
import com.kbi.provisioning.application.port.out.UnitOfWork;
import com.kbi.provisioning.domain.Proof;
import java.time.Instant;
import java.util.UUID;

/** Keeps what the owners published about each application. */
public class EvidenceService implements EvidenceUseCase {
  private final UnitOfWork unitOfWork;
  private final Inbox inbox;
  private final Proofs proofs;

  /** Creates the evidence service from its collaborators. */
  public EvidenceService(UnitOfWork unitOfWork, Inbox inbox, Proofs proofs) {
    this.unitOfWork = unitOfWork;
    this.inbox = inbox;
    this.proofs = proofs;
  }

  @Override
  public void decided(Delivery delivery, UUID decisionId, String outcome, Instant at) {
    once(
        delivery,
        () ->
            proofs.decided(delivery.applicationId(), new Proof.Decision(decisionId, outcome, at)));
  }

  @Override
  public void reviewed(Delivery delivery, String outcome, Instant at) {
    once(delivery, () -> proofs.reviewed(delivery.applicationId(), new Proof.Review(outcome, at)));
  }

  @Override
  public void signed(Delivery delivery, String termsDigest, Instant at) {
    once(delivery, () -> proofs.signed(delivery.applicationId(), termsDigest, at));
  }

  @Override
  public void voided(Delivery delivery, Instant at) {
    once(delivery, () -> proofs.voided(delivery.applicationId(), at));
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
