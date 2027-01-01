package com.kbi.integration.application.service;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.application.port.in.TelcoUseCase;
import com.kbi.integration.application.port.out.TelcoGateway;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.Operation;

/** Telco operations. */
public class TelcoService implements TelcoUseCase {
  private final ProviderCalls calls;
  private final TelcoGateway telco;

  /** Creates the service from its collaborators. */
  public TelcoService(ProviderCalls calls, TelcoGateway telco) {
    this.calls = calls;
    this.telco = telco;
  }

  @Override
  public Performed<Messages.SimOwner> checkSimOwner(
      CallerRequest request, Messages.Subscriber subscriber) {
    return calls.perform(
        Operation.CHECK_SIM_OWNER, request, call -> telco.checkSimOwner(call, subscriber));
  }

  @Override
  public Performed<Void> sendSms(CallerRequest request, Messages.Sms sms) {
    return calls.perform(Operation.SEND_SMS, request, call -> telco.sendSms(call, sms));
  }
}
