package com.kbi.integration.application.service;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.application.port.in.MessagingUseCase;
import com.kbi.integration.application.port.out.EmailGateway;
import com.kbi.integration.application.port.out.PushGateway;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.Operation;

/** Push messages and email. */
public class MessagingService implements MessagingUseCase {
  private final ProviderCalls calls;
  private final PushGateway push;
  private final EmailGateway mail;

  /** Creates the service from its collaborators. */
  public MessagingService(ProviderCalls calls, PushGateway push, EmailGateway mail) {
    this.calls = calls;
    this.push = push;
    this.mail = mail;
  }

  @Override
  public Performed<Void> sendPush(CallerRequest request, Messages.Push message) {
    return calls.perform(Operation.SEND_PUSH, request, call -> push.send(call, message));
  }

  @Override
  public Performed<Void> sendEmail(CallerRequest request, Messages.Email message) {
    return calls.perform(Operation.SEND_EMAIL, request, call -> mail.send(call, message));
  }
}
