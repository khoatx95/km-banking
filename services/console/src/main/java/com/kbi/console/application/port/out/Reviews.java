package com.kbi.console.application.port.out;

import com.kbi.console.application.model.CaseDetails;
import com.kbi.console.application.model.CaseSummary;
import com.kbi.console.application.model.Identity;
import com.kbi.console.application.model.OpenedFile;
import com.kbi.console.application.model.Page;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The review service, called with the token of the person. */
public interface Reviews {
  /** The waiting cases, in the order of review. */
  Page<CaseSummary> queue(String token, @Nullable String cursor);

  /** A case with its findings. */
  CaseDetails details(String token, UUID caseId);

  /** Takes the case. */
  void take(String token, UUID caseId);

  /** Puts the case back into the queue. */
  void release(String token, UUID caseId);

  /** Proposes an outcome. */
  void propose(String token, UUID caseId, String outcome, String reason);

  /** Confirms the proposal or sends the case back. */
  void confirm(String token, UUID caseId, boolean agreed);

  /** Opens the identity number; review audits it before it answers. */
  Identity openIdentity(String token, UUID caseId);

  /** Opens one file; review audits it before it answers. */
  OpenedFile openFile(String token, UUID caseId, UUID fileId);
}
