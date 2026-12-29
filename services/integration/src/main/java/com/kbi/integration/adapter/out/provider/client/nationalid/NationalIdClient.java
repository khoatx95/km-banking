package com.kbi.integration.adapter.out.provider.client.nationalid;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Identities;
import com.kbi.integration.domain.ProviderCall;

/** What a provider of this capability does; a failure is thrown. */
public interface NationalIdClient {
  /** Checks the signed chip data. */
  Answer<Identities.ChipVerification> verifyChip(ProviderCall call, Identities.Chip chip);

  /** Reads identity data. */
  Answer<Identities.Identity> readIdentity(ProviderCall call, Identities.IdentityRequest request);
}
