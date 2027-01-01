package com.kbi.document.application.port.in;

import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.StoredFile;
import java.util.List;
import java.util.UUID;

/** The files of an application (PRD-001 FR-020). */
public interface FileUseCase {
  /** Stores the file, encrypted. A repeat with the same content returns what is stored. */
  StoredFile upload(UUID applicationId, UUID fileId, FileKind kind, byte[] content);

  /** The files of the application, the latest first. */
  List<StoredFile> files(UUID applicationId);
}
