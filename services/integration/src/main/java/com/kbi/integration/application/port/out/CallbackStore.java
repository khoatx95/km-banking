package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Outcome;
import java.util.UUID;

/** The provider callbacks accepted. */
public interface CallbackStore {
  /** Stores a callback; false when it was stored before. */
  boolean add(String provider, String callbackId, UUID operationId, Outcome outcome);
}
