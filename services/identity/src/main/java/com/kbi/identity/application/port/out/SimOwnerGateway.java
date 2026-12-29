package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.Subscriber;
import com.kbi.identity.domain.OwnerOutcome;
import java.util.UUID;

/** Asks the telecom operator through the integration service. */
public interface SimOwnerGateway {
  /** Whether the number is registered to the subscriber. */
  OwnerOutcome check(UUID applicationId, String reference, Subscriber subscriber);
}
