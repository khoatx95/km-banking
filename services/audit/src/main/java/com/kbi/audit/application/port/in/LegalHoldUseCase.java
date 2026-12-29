package com.kbi.audit.application.port.in;

import com.kbi.audit.application.model.HoldView;
import com.kbi.audit.domain.HoldTerms;
import java.util.UUID;

/** Legal holds with two people (FR-026). */
public interface LegalHoldUseCase {
  /** Records that one person asks for a change of the hold. */
  HoldView request(UUID applicationId, HoldTerms terms, String person);

  /** Confirms a request as a second person. */
  HoldView confirm(UUID requestId, String person);

  /** The request with the services that applied it. */
  HoldView find(UUID requestId);
}
