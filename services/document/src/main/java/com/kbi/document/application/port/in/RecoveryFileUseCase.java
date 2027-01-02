package com.kbi.document.application.port.in;

import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.StoredFile;
import java.util.List;
import java.util.UUID;

/** The files that a customer captures for a recovery of credentials (PRD-005 FR-010). */
public interface RecoveryFileUseCase {
  /** Stores a capture, while the recovery waits for its evidence and has the consent. */
  StoredFile upload(UUID recoveryId, UUID fileId, FileKind kind, byte[] content);

  /** The stored files of the recovery, the latest first. */
  List<StoredFile> files(UUID recoveryId);
}
