package com.kbi.provisioning.application.port.out;

import com.kbi.provisioning.domain.Applicant;
import java.util.UUID;

/** The customer data, held by the application service. */
public interface Applicants {
  /**
   * The newest data of the applicant.
   *
   * @throws com.kbi.provisioning.domain.RefusedException when it cannot be read or is incomplete
   */
  Applicant read(UUID applicationId);
}
