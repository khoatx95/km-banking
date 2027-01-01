package com.kbi.integration.adapter.out.provider.client.ekycvendor;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Faces;
import com.kbi.integration.domain.ProviderCall;

/**
 * What an eKYC vendor does; a failure is thrown. The number of the attempt chooses the read grant
 * of each image, because a grant can be used once.
 */
public interface EkycVendorClient {
  /** Reads the printed text of the card. */
  Answer<Faces.Text> extractText(
      ProviderCall call, Faces.Image front, Faces.Image back, int attempt);

  /** Compares two faces. */
  Answer<Faces.Score> matchFaces(
      ProviderCall call, Faces.Image portrait, Faces.Image selfie, int attempt);

  /** Scores whether the image is a presentation attack. */
  Answer<Faces.Score> detectAttack(ProviderCall call, Faces.Image selfie, int attempt);
}
