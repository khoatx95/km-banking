package com.kbi.review.application.port.out;

import com.kbi.review.application.model.Content;
import com.kbi.review.application.model.FileRef;
import com.kbi.review.application.model.Identity;
import java.util.List;
import java.util.UUID;

/** The files of an application in the document service. */
public interface Files {
  /** The newest files of the application, the latest first. */
  List<FileRef> list(UUID applicationId);

  /** The captures of the recovery, newest first. */
  List<FileRef> captures(UUID recoveryId);

  /** The values on the chip that the CHIP file holds. */
  Identity identity(UUID applicationId, UUID fileId);

  /** The content of one file, read once with a grant (PRD-001 FR-021). */
  Content read(UUID applicationId, UUID fileId);
}
