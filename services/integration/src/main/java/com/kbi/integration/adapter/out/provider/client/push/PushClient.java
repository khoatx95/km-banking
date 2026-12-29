package com.kbi.integration.adapter.out.provider.client.push;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;

/** What a provider of this capability does; a failure is thrown. */
public interface PushClient {
  /** Sends a push message. */
  Answer<Void> send(ProviderCall call, Messages.Push push);
}
