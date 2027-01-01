package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.adapter.out.provider.client.email.EmailClient;
import com.kbi.integration.application.port.out.EmailGateway;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The email client within its lanes. */
public class LanedEmail implements EmailGateway {
  private final Lanes lanes;
  private final EmailClient client;

  /** Creates the gateway from its collaborators. */
  public LanedEmail(Lanes lanes, EmailClient client) {
    this.lanes = lanes;
    this.client = client;
  }

  @Override
  public Reply<Void> send(ProviderCall call, Messages.Email email) {
    return lanes.run(Operation.SEND_EMAIL, attempt -> client.send(call, email));
  }
}
