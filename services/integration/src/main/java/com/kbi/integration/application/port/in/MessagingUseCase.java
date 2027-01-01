package com.kbi.integration.application.port.in;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.domain.Messages;

/** Push messages and email. */
public interface MessagingUseCase {
  /** Sends a push message. */
  Performed<Void> sendPush(CallerRequest request, Messages.Push push);

  /** Sends an email. */
  Performed<Void> sendEmail(CallerRequest request, Messages.Email email);
}
