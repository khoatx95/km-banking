package com.kbi.document.application.port.out;

import com.kbi.document.application.model.RecoveryView;
import java.util.Optional;
import java.util.UUID;

/** The recoveries that identity keeps. */
public interface RecoveryGateway {
  /** The recovery, if identity knows it. */
  Optional<RecoveryView> find(UUID recoveryId);
}
