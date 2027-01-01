package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The telco. Every call passes the limits of its adapter. */
public interface TelcoGateway {
  /** Compares the number with the person. */
  Reply<Messages.SimOwner> checkSimOwner(ProviderCall call, Messages.Subscriber subscriber);

  /** Sends one text message. */
  Reply<Void> sendSms(ProviderCall call, Messages.Sms sms);
}
