package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.adapter.out.provider.client.telco.TelcoClient;
import com.kbi.integration.application.port.out.TelcoGateway;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The telco client within its lanes. */
public class LanedTelco implements TelcoGateway {
  private final Lanes lanes;
  private final TelcoClient client;

  /** Creates the gateway from its collaborators. */
  public LanedTelco(Lanes lanes, TelcoClient client) {
    this.lanes = lanes;
    this.client = client;
  }

  @Override
  public Reply<Messages.SimOwner> checkSimOwner(ProviderCall call, Messages.Subscriber subscriber) {
    return lanes.run(Operation.CHECK_SIM_OWNER, attempt -> client.checkSimOwner(call, subscriber));
  }

  @Override
  public Reply<Void> sendSms(ProviderCall call, Messages.Sms sms) {
    return lanes.run(Operation.SEND_SMS, attempt -> client.sendSms(call, sms));
  }
}
