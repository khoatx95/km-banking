package com.kbi.screening.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** The customers of the bank, reached through integration. */
public interface CoreBankingGateway {
  /** Whether a customer has the identity number; empty when it cannot be found out now. */
  Optional<Boolean> isCustomer(UUID applicationId, String reference, String identityNumber);
}
