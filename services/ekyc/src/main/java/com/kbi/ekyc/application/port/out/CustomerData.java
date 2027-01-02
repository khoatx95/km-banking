package com.kbi.ekyc.application.port.out;

import com.kbi.ekyc.domain.ChipData;
import java.util.Optional;
import java.util.UUID;

/** What the application service holds about the applicant, and what it is given. */
public interface CustomerData {
  /**
   * The reference of the applicant's consent to ask the national identity system; empty without it.
   */
  Optional<String> nationalIdConsent(UUID applicationId);

  /** The identity number that the account was opened with. */
  String identityNumber(UUID applicationId);

  /** Records the values read from the chip as the data of the applicant (PRD-001 FR-013). */
  void recordChip(UUID applicationId, UUID commandId, ChipData chip);
}
