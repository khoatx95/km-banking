package com.kbi.identity.application.service;

import com.kbi.identity.application.model.PendingCode;
import com.kbi.identity.application.port.in.SendCodesUseCase;
import com.kbi.identity.application.port.out.CodeQueue;
import com.kbi.identity.application.port.out.SmsGateway;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.RefusedException;
import java.time.Clock;
import java.util.List;

/** Sends the waiting codes, so that no request waits for an SMS (SAD-001 Start and first steps). */
public class CodeSendingService implements SendCodesUseCase {
  private static final int BATCH = 50;

  private final UnitOfWork unitOfWork;
  private final CodeQueue queue;
  private final SmsGateway sms;
  private final Clock clock;

  /** Creates the sending service from its collaborators. */
  public CodeSendingService(UnitOfWork unitOfWork, CodeQueue queue, SmsGateway sms, Clock clock) {
    this.unitOfWork = unitOfWork;
    this.queue = queue;
    this.sms = sms;
    this.clock = clock;
  }

  @Override
  public int sendDue() {
    List<PendingCode> due = unitOfWork.execute(() -> queue.claim(clock.instant(), BATCH));
    int sent = 0;
    for (PendingCode code : due) {
      try {
        sms.sendCode(code);
      } catch (RefusedException unavailable) {
        // The claim runs out, and a later run tries again while the code is valid.
        continue;
      }
      unitOfWork.execute(() -> {
        queue.sent(code.verificationId());
        return true;
      });
      sent++;
    }
    return sent;
  }
}
