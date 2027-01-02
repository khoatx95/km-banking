package com.kbi.ekyc.application.port.out;

import com.kbi.ekyc.application.model.Score;
import com.kbi.ekyc.application.model.TextResult;
import com.kbi.ekyc.domain.ChipData;
import com.kbi.ekyc.domain.Registered;
import com.kbi.ekyc.domain.SignedHashes;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The national identity system and the eKYC vendor, reached through integration. A definite refusal
 * is an empty answer or false; anything else that is no answer is a refusal of the request.
 */
public interface Verification {
  /** The hashes that the security object of the chip signs; empty when it is not genuine. */
  Optional<SignedHashes> signedHashes(UUID applicationId, String reference, ChipData claimed);

  /** What the national identity system holds about the number; empty when it does not know it. */
  Optional<Registered> registered(
      UUID applicationId, String reference, String identityNumber, String consent);

  /** The printed text of the card. */
  Optional<TextResult> cardText(
      UUID applicationId, String reference, List<String> front, List<String> back);

  /** How alike the portrait of the chip and the selfie are. */
  Optional<Score> likeness(
      UUID applicationId, String reference, List<String> portrait, List<String> selfie);

  /** How likely the selfie is a presentation attack. */
  Optional<Score> attack(UUID applicationId, String reference, List<String> selfie);
}
