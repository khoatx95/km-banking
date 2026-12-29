package com.kbi.integration.adapter.out.provider.client.telco;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;

/** What a provider of this capability does; a failure is thrown. */
public interface TelcoClient {
  /** Compares the number with the person. */
  Answer<Messages.SimOwner> checkSimOwner(ProviderCall call, Messages.Subscriber subscriber);

  /** Sends a text message. */
  Answer<Void> sendSms(ProviderCall call, Messages.Sms sms);
}
