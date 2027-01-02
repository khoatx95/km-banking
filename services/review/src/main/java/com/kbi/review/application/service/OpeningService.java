package com.kbi.review.application.service;

import com.kbi.review.application.model.Content;
import com.kbi.review.application.model.FileRef;
import com.kbi.review.application.model.Identity;
import com.kbi.review.application.port.in.OpeningUseCase;
import com.kbi.review.application.port.out.AuditTrail;
import com.kbi.review.application.port.out.Cases;
import com.kbi.review.application.port.out.Files;
import com.kbi.review.application.port.out.Signals;
import com.kbi.review.application.port.out.UnitOfWork;
import com.kbi.review.domain.AuditFact;
import com.kbi.review.domain.Refusal;
import com.kbi.review.domain.RefusedException;
import com.kbi.review.domain.ReviewCase;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Opens a masked value or image for the reviewer who holds the case. The audit entry is committed
 * before the content is read, so no content leaves without one (PRD-001 FR-034, SAD-001).
 */
public class OpeningService implements OpeningUseCase {
  private final UnitOfWork unitOfWork;
  private final Cases cases;
  private final Files files;
  private final AuditTrail audit;
  private final Signals signals;

  /** Creates the service from its collaborators. */
  public OpeningService(
      UnitOfWork unitOfWork, Cases cases, Files files, AuditTrail audit, Signals signals) {
    this.unitOfWork = unitOfWork;
    this.cases = cases;
    this.files = files;
    this.audit = audit;
    this.signals = signals;
  }

  @Override
  public Identity identity(UUID caseId, String reviewer) {
    ReviewCase held = held(caseId, reviewer);
    if (held.recovery() != null) {
      // A case about a recovery shows the two selfies only.
      throw new RefusedException(Refusal.UNKNOWN);
    }
    UUID chip = fileOf(held, found -> "CHIP".equals(found.kind())).fileId();
    opening(caseId, reviewer, "identity-opened", chip);
    return files.identity(held.applicationId(), chip);
  }

  @Override
  public Content file(UUID caseId, String reviewer, UUID fileId) {
    ReviewCase held = held(caseId, reviewer);
    fileOf(held, found -> fileId.equals(found.fileId()));
    opening(caseId, reviewer, "file-opened", fileId);
    return files.read(held.applicationId(), fileId);
  }

  private ReviewCase held(UUID caseId, String reviewer) {
    return unitOfWork.execute(() -> {
      ReviewCase found =
          cases.lock(caseId).orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
      found.requireHeldBy(reviewer);
      return found;
    });
  }

  private FileRef fileOf(ReviewCase held, Predicate<FileRef> wanted) {
    return CaseFiles.of(files, held).stream()
        .filter(wanted)
        .findFirst()
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  private void opening(UUID caseId, String reviewer, String action, UUID fileId) {
    unitOfWork.execute(() -> {
      // The case may have left the reviewer since the files were listed.
      ReviewCase found = held(caseId, reviewer);
      audit.write(
          new AuditFact(reviewer, action, "COMPLETED", List.of(), fileId.toString()),
          found.applicationId());
      signals.valueOpened();
      return found;
    });
  }
}
