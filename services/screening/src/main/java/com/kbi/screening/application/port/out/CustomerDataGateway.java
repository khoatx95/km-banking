package com.kbi.screening.application.port.out;

import com.kbi.screening.application.model.Applicant;
import java.util.Optional;
import java.util.UUID;

/** The customer data, owned by the application service. */
public interface CustomerDataGateway {
  /** The applicant, when the data holds at least the name and the identity number. */
  Optional<Applicant> applicant(UUID applicationId);
}
