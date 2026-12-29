package com.kbi.integration.application.port.in;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.domain.Identities;

/** Operations of the national ID system. */
public interface NationalIdUseCase {
  /** Checks the chip data. */
  Performed<Identities.ChipVerification> verifyChip(CallerRequest request, Identities.Chip chip);

  /** Reads identity data, with recorded consent. */
  Performed<Identities.Identity> readIdentity(
      CallerRequest request, Identities.IdentityRequest identity);
}
