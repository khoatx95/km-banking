package com.kbi.console.application.port.in;

import com.kbi.console.application.model.CaseDetails;
import com.kbi.console.application.model.CaseSummary;
import com.kbi.console.application.model.Identity;
import com.kbi.console.application.model.OpenedFile;
import com.kbi.console.application.model.Page;
import com.kbi.console.domain.Reason;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Review of cases in a session (PRD-004 FR-015 to FR-017). */
public interface ReviewUseCase {
  /** The waiting cases. */
  Page<CaseSummary> queue(String sessionId, @Nullable String cursor);

  /** A case with its findings. */
  CaseDetails details(String sessionId, UUID caseId);

  /** Takes the case. */
  void take(String sessionId, UUID caseId);

  /** Releases the case. */
  void release(String sessionId, UUID caseId);

  /** Proposes the outcome of the reason. */
  void propose(String sessionId, UUID caseId, Reason reason);

  /** Confirms the proposal or sends it back. */
  void confirm(String sessionId, UUID caseId, boolean agreed);

  /** Opens the identity number. */
  Identity openIdentity(String sessionId, UUID caseId);

  /** Opens one file. */
  OpenedFile openFile(String sessionId, UUID caseId, UUID fileId);
}
