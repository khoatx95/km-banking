package com.kbi.integration.application.port.in;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.domain.Messages;

/** Operations of the telco. */
public interface TelcoUseCase {
  /** Checks the owner of a number. */
  Performed<Messages.SimOwner> checkSimOwner(CallerRequest request, Messages.Subscriber subscriber);

  /** Sends a text message. */
  Performed<Void> sendSms(CallerRequest request, Messages.Sms sms);
}
