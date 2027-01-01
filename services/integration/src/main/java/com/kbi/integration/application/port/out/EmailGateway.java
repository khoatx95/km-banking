package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The mail server. Every call passes the limits of its adapter. */
public interface EmailGateway {
  /** Sends one email. */
  Reply<Void> send(ProviderCall call, Messages.Email email);
}
