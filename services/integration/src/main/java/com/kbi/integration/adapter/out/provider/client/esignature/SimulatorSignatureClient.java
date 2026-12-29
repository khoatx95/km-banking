package com.kbi.integration.adapter.out.provider.client.esignature;

import com.kbi.integration.adapter.out.provider.http.ProviderHttp;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Signatures;

/** The client of the simulated provider. */
public class SimulatorSignatureClient implements SignatureClient {
  private final ProviderHttp http;

  /** Creates the client from the connection of its adapter. */
  public SimulatorSignatureClient(ProviderHttp http) {
    this.http = http;
  }

  @Override
  public Answer<Void> startSigning(ProviderCall call, Signatures.Request request) {
    return http.post("start-signing", call, request, Void.class);
  }

  @Override
  public Answer<Signatures.Evidence> evidence(
      ProviderCall call, Signatures.EvidenceRequest request) {
    return http.post("evidence", call, request, Signatures.Evidence.class);
  }
}
