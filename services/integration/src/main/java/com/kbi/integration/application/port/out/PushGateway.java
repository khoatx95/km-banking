package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The push service. Every call passes the limits of its adapter. */
public interface PushGateway {
  /** Sends a push message; the provider only accepts it. */
  Reply<Void> send(ProviderCall call, Messages.Push push);
}
