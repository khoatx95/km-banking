package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.adapter.out.provider.client.push.PushClient;
import com.kbi.integration.application.port.out.PushGateway;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The push client within its lanes. */
public class LanedPush implements PushGateway {
  private final Lanes lanes;
  private final PushClient client;

  /** Creates the gateway from its collaborators. */
  public LanedPush(Lanes lanes, PushClient client) {
    this.lanes = lanes;
    this.client = client;
  }

  @Override
  public Reply<Void> send(ProviderCall call, Messages.Push push) {
    return lanes.run(Operation.SEND_PUSH, attempt -> client.send(call, push));
  }
}
