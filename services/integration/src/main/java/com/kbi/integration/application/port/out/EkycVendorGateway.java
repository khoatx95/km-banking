package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Faces;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The eKYC vendor. Every call passes the limits of its adapter. */
public interface EkycVendorGateway {
  /** Reads the printed text of the card. */
  Reply<Faces.Text> extractText(ProviderCall call, Faces.Image front, Faces.Image back);

  /** Compares two faces. */
  Reply<Faces.Score> matchFaces(ProviderCall call, Faces.Image portrait, Faces.Image selfie);

  /** Scores whether the image is a presentation attack. */
  Reply<Faces.Score> detectAttack(ProviderCall call, Faces.Image selfie);
}
