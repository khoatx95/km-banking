package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.adapter.out.provider.client.nationalid.NationalIdClient;
import com.kbi.integration.application.port.out.NationalIdGateway;
import com.kbi.integration.domain.Identities;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The nationalid client within its lanes. */
public class LanedNationalId implements NationalIdGateway {
  private final Lanes lanes;
  private final NationalIdClient client;

  /** Creates the gateway from its collaborators. */
  public LanedNationalId(Lanes lanes, NationalIdClient client) {
    this.lanes = lanes;
    this.client = client;
  }

  @Override
  public Reply<Identities.ChipVerification> verifyChip(ProviderCall call, Identities.Chip chip) {
    return lanes.run(Operation.VERIFY_CHIP, attempt -> client.verifyChip(call, chip));
  }

  @Override
  public Reply<Identities.Identity> readIdentity(
      ProviderCall call, Identities.IdentityRequest request) {
    return lanes.run(Operation.READ_IDENTITY, attempt -> client.readIdentity(call, request));
  }
}
