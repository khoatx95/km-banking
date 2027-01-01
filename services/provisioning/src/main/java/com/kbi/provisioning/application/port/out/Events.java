package com.kbi.provisioning.application.port.out;

import com.kbi.provisioning.domain.ProvisioningRequest;
import java.time.LocalDate;

/** The events of provisioning, written into the current transaction. */
public interface Events {
  /** The account of the application exists. */
  void accountCreated(ProvisioningRequest request);

  /** Five tries failed, the last one for the reason. */
  void attemptsExhausted(ProvisioningRequest request, String reasonCode);

  /** The records are closed, or there were none. */
  void accountClosed(ProvisioningRequest request, LocalDate closedOn);
}
