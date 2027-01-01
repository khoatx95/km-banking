package com.kbi.provisioning.application.port.in;

import com.kbi.provisioning.application.model.OpeningStatus;
import java.util.UUID;

/** What an operator reads before retrying or abandoning an application (PRD-001 FR-037). */
public interface OpeningStatusUseCase {
  /** The status, refused as unknown when no account was asked for. */
  OpeningStatus of(UUID applicationId);
}
