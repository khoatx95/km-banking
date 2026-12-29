package com.kbi.integration.adapter.out.provider.client.nationalid;

import com.kbi.integration.adapter.out.provider.http.ProviderHttp;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Identities;
import com.kbi.integration.domain.ProviderCall;

/** The client of the simulated provider. */
public class SimulatorNationalIdClient implements NationalIdClient {
  private final ProviderHttp http;

  /** Creates the client from the connection of its adapter. */
  public SimulatorNationalIdClient(ProviderHttp http) {
    this.http = http;
  }

  @Override
  public Answer<Identities.ChipVerification> verifyChip(ProviderCall call, Identities.Chip chip) {
    return http.post("verify-chip", call, chip, Identities.ChipVerification.class);
  }

  @Override
  public Answer<Identities.Identity> readIdentity(
      ProviderCall call, Identities.IdentityRequest request) {
    return http.post("read-identity", call, request, Identities.Identity.class);
  }
}
