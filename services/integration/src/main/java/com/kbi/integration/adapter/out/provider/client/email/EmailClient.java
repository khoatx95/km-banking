package com.kbi.integration.adapter.out.provider.client.email;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;

/** What a provider of this capability does; a failure is thrown. */
public interface EmailClient {
  /** Sends an email. */
  Answer<Void> send(ProviderCall call, Messages.Email email);
}
