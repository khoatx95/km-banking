package com.kbi.integration.application.service;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.application.port.in.NationalIdUseCase;
import com.kbi.integration.application.port.out.NationalIdGateway;
import com.kbi.integration.domain.Identities;
import com.kbi.integration.domain.Operation;

/** National ID operations. */
public class NationalIdService implements NationalIdUseCase {
  private final ProviderCalls calls;
  private final NationalIdGateway nationalId;

  /** Creates the service from its collaborators. */
  public NationalIdService(ProviderCalls calls, NationalIdGateway nationalId) {
    this.calls = calls;
    this.nationalId = nationalId;
  }

  @Override
  public Performed<Identities.ChipVerification> verifyChip(
      CallerRequest request, Identities.Chip chip) {
    return calls.perform(Operation.VERIFY_CHIP, request, call -> nationalId.verifyChip(call, chip));
  }

  @Override
  public Performed<Identities.Identity> readIdentity(
      CallerRequest request, Identities.IdentityRequest identity) {
    return calls.perform(
        Operation.READ_IDENTITY, request, call -> nationalId.readIdentity(call, identity));
  }
}
