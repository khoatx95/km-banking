package com.kbi.integration.adapter.out.provider.client.email;

import com.kbi.integration.adapter.out.provider.http.ProviderHttp;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;

/** The client of the simulated provider. */
public class SimulatorEmailClient implements EmailClient {
  private final ProviderHttp http;

  /** Creates the client from the connection of its adapter. */
  public SimulatorEmailClient(ProviderHttp http) {
    this.http = http;
  }

  @Override
  public Answer<Void> send(ProviderCall call, Messages.Email email) {
    return http.post("send", call, email, Void.class);
  }
}
