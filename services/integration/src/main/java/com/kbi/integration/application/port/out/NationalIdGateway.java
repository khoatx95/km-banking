package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Identities;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The national ID system. Every call passes the limits of its adapter. */
public interface NationalIdGateway {
  /** Checks the signed chip data. */
  Reply<Identities.ChipVerification> verifyChip(ProviderCall call, Identities.Chip chip);

  /** Reads the data held about the person. */
  Reply<Identities.Identity> readIdentity(ProviderCall call, Identities.IdentityRequest request);
}
