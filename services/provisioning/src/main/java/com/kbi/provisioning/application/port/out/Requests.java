package com.kbi.provisioning.application.port.out;

import com.kbi.provisioning.application.model.OpeningStatus;
import com.kbi.provisioning.domain.ProvisioningRequest;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The requests and their tries. */
public interface Requests {
  /** The request of the application, locked until the transaction ends. */
  Optional<ProvisioningRequest> lock(UUID applicationId);

  /** Where the request of the application stands, without a lock. */
  Optional<OpeningStatus> status(UUID applicationId);

  /** Stores the request, new or changed. */
  void save(ProvisioningRequest request);

  /** Records that the try with the request's newest number started. */
  void started(ProvisioningRequest request, Instant at);

  /** Records how that try ended, in a code. */
  void finished(ProvisioningRequest request, String outcome, Instant at);
}
