package com.kbi.integration.adapter.out.provider.client.telco;

import com.kbi.integration.adapter.out.provider.http.ProviderHttp;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;

/** The client of the simulated provider. */
public class SimulatorTelcoClient implements TelcoClient {
  private final ProviderHttp http;

  /** Creates the client from the connection of its adapter. */
  public SimulatorTelcoClient(ProviderHttp http) {
    this.http = http;
  }

  @Override
  public Answer<Messages.SimOwner> checkSimOwner(
      ProviderCall call, Messages.Subscriber subscriber) {
    return http.post("sim-owner", call, subscriber, Messages.SimOwner.class);
  }

  @Override
  public Answer<Void> sendSms(ProviderCall call, Messages.Sms sms) {
    return http.post("sms", call, sms, Void.class);
  }
}
