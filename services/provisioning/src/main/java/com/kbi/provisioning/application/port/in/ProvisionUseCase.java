package com.kbi.provisioning.application.port.in;

import com.kbi.provisioning.application.model.Delivery;
import com.kbi.provisioning.domain.Command;

/** The command to open an account. */
public interface ProvisionUseCase {
  /**
   * Makes one try for the command; a command whose result exists publishes it again (SAD-001
   * Commands and results).
   */
  void provision(Delivery delivery, Command command);
}
