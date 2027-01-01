package com.kbi.document.application.port.out;

import com.kbi.document.domain.ConsentPurpose;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What the application service holds of the applicant. */
public interface ApplicantGateway {
  /** The consents of the application; none when the application is not known. */
  Set<ConsentPurpose> consents(UUID applicationId);

  /** The name of the applicant, when the data holds one. */
  Optional<String> fullName(UUID applicationId);
}
