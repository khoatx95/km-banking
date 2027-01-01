package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.OwnerCheck;
import java.util.Optional;
import java.util.UUID;

/** The results of the checks of the owner of a number. */
public interface OwnerChecks {
  /** The stored result of the application. */
  Optional<OwnerCheck> find(UUID applicationId);

  /** Stores the result, replacing an earlier one. */
  void save(UUID applicationId, OwnerCheck check);
}
