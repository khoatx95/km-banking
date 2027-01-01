package com.kbi.application.application.port.out;

import com.kbi.application.application.model.EarlierRequest;
import java.util.Optional;
import java.util.UUID;

/** Idempotency keys already used, and what each request produced (PRD-001 FR-004). */
public interface RequestKeys {
  /** The earlier request with the key. */
  Optional<EarlierRequest> find(UUID applicationId, String key);

  /** Remembers the request with the key. */
  void keep(UUID applicationId, String key, EarlierRequest request);
}
