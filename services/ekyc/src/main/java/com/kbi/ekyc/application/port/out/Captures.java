package com.kbi.ekyc.application.port.out;

import com.kbi.ekyc.application.model.CaptureFiles;
import com.kbi.ekyc.application.model.RecoveryCaptures;
import com.kbi.ekyc.domain.ChipFile;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The captured files in the document service. Each read is allowed by a one-time grant. */
public interface Captures {
  /** The newest files of the application; empty when one of them is missing. */
  Optional<CaptureFiles> newest(UUID applicationId);

  /** The newest captures of the recovery; empty when one of them is missing. */
  Optional<RecoveryCaptures> ofRecovery(UUID recoveryId);

  /** The selfie that the onboarding of the application was checked with, if it is still held. */
  Optional<UUID> onboardingSelfie(UUID applicationId);

  /**
   * What the app read from the chip; empty for a file in the format that holds no data groups,
   * which counts as not captured.
   */
  Optional<ChipFile> chip(UUID applicationId, UUID fileId);

  /** Grants with which the integration service reads the file, one for each of its attempts. */
  List<String> vendorGrants(UUID applicationId, UUID fileId);
}
