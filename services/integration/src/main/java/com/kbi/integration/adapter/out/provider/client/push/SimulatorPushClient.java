package com.kbi.integration.adapter.out.provider.client.push;

import com.kbi.integration.adapter.out.provider.http.ProviderHttp;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;

/** The client of the simulated provider. */
public class SimulatorPushClient implements PushClient {
  private final ProviderHttp http;

  /** Creates the client from the connection of its adapter. */
  public SimulatorPushClient(ProviderHttp http) {
    this.http = http;
  }

  @Override
  public Answer<Void> send(ProviderCall call, Messages.Push push) {
    return http.post("send", call, push, Void.class);
  }
}
