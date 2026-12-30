package com.kbi.provisioning.application.service;

import com.kbi.provisioning.application.model.OpeningStatus;
import com.kbi.provisioning.application.port.in.OpeningStatusUseCase;
import com.kbi.provisioning.application.port.out.Requests;
import com.kbi.provisioning.domain.Refusal;
import com.kbi.provisioning.domain.RefusedException;
import java.util.UUID;

/** Reads the status of an account opening. It holds no customer data, so it is not audited. */
public class OpeningStatusService implements OpeningStatusUseCase {
  private final Requests requests;

  /** Creates the service. */
  public OpeningStatusService(Requests requests) {
    this.requests = requests;
  }

  @Override
  public OpeningStatus of(UUID applicationId) {
    return requests.status(applicationId).orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }
}
