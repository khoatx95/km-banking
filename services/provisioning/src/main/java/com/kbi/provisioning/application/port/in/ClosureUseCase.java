package com.kbi.provisioning.application.port.in;

import com.kbi.provisioning.application.model.Delivery;
import java.util.UUID;

/** The command to close the records of an abandoned application. */
public interface ClosureUseCase {
  /**
   * Makes one try to close the account and the customer record; succeeds when there is nothing to
   * close (SAD-001 Compensation).
   */
  void close(Delivery delivery, UUID commandId);
}
