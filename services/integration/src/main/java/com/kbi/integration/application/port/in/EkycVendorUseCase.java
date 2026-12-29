package com.kbi.integration.application.port.in;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.domain.Faces;

/** Operations of the eKYC vendor. */
public interface EkycVendorUseCase {
  /** Reads the card. */
  Performed<Faces.Text> extractText(CallerRequest request, Faces.Image front, Faces.Image back);

  /** Compares two faces. */
  Performed<Faces.Score> matchFaces(
      CallerRequest request, Faces.Image portrait, Faces.Image selfie);

  /** Detects a presentation attack. */
  Performed<Faces.Score> detectAttack(CallerRequest request, Faces.Image selfie);
}
