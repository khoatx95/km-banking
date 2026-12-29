package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.Identity;
import java.util.Optional;
import java.util.UUID;

/** Reads customer data from the application service, which owns it. */
public interface CustomerDataGateway {
  /** The identity the applicant gave, when both values are there. */
  Optional<Identity> identity(UUID applicationId);
}
