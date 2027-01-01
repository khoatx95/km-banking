package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.adapter.out.provider.client.ekycvendor.EkycVendorClient;
import com.kbi.integration.application.port.out.EkycVendorGateway;
import com.kbi.integration.domain.Faces;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The ekycvendor client within its lanes. */
public class LanedEkycVendor implements EkycVendorGateway {
  private final Lanes lanes;
  private final EkycVendorClient client;

  /** Creates the gateway from its collaborators. */
  public LanedEkycVendor(Lanes lanes, EkycVendorClient client) {
    this.lanes = lanes;
    this.client = client;
  }

  @Override
  public Reply<Faces.Text> extractText(ProviderCall call, Faces.Image front, Faces.Image back) {
    return lanes.run(
        Operation.EXTRACT_TEXT, attempt -> client.extractText(call, front, back, attempt));
  }

  @Override
  public Reply<Faces.Score> matchFaces(
      ProviderCall call, Faces.Image portrait, Faces.Image selfie) {
    return lanes.run(
        Operation.MATCH_FACES, attempt -> client.matchFaces(call, portrait, selfie, attempt));
  }

  @Override
  public Reply<Faces.Score> detectAttack(ProviderCall call, Faces.Image selfie) {
    return lanes.run(
        Operation.DETECT_ATTACK, attempt -> client.detectAttack(call, selfie, attempt));
  }
}
