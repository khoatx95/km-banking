package com.kbi.review.application.service;

import com.kbi.review.application.model.FileRef;
import com.kbi.review.application.port.out.Files;
import com.kbi.review.domain.RecoveryReview;
import com.kbi.review.domain.ReviewCase;
import java.util.ArrayList;
import java.util.List;

/**
 * The files that a case shows: those of the application, or for a recovery the new and the earlier
 * selfie and nothing else (PRD-005 FR-018).
 */
final class CaseFiles {
  /** The kind under which the selfie of the recovery is shown. */
  private static final String NEW_SELFIE = "RECOVERY_SELFIE";

  private static final String SELFIE = "SELFIE";

  private CaseFiles() {}

  static List<FileRef> of(Files files, ReviewCase found) {
    RecoveryReview recovery = found.recovery();
    if (recovery == null) {
      return files.list(found.applicationId());
    }
    var shown = new ArrayList<FileRef>();
    // Both lists are newest first.
    files.captures(recovery.recoveryId()).stream()
        .filter(file -> SELFIE.equals(file.kind()))
        .findFirst()
        .map(file -> new FileRef(file.fileId(), NEW_SELFIE, file.uploadedAt()))
        .ifPresent(shown::add);
    files.list(found.applicationId()).stream()
        .filter(file -> SELFIE.equals(file.kind()))
        .findFirst()
        .ifPresent(shown::add);
    return shown;
  }
}
