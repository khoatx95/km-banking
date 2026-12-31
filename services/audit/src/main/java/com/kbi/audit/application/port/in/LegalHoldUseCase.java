package com.kbi.audit.application.port.in;

import com.kbi.audit.application.model.HoldPage;
import com.kbi.audit.application.model.HoldPosition;
import com.kbi.audit.application.model.HoldView;
import com.kbi.audit.domain.HoldStatus;
import com.kbi.audit.domain.HoldTerms;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Legal holds with two people (FR-026). */
public interface LegalHoldUseCase {
  /** Records that one person asks for a change of the hold. */
  HoldView request(UUID applicationId, HoldTerms terms, String person);

  /** Confirms a request as a second person. */
  HoldView confirm(UUID requestId, String person);

  /** A page of the requests of the status, the oldest first (PRD-004 FR-022). */
  HoldPage list(HoldStatus status, @Nullable HoldPosition after, int limit);

  /** The request with the services that applied it. */
  HoldView find(UUID requestId);
}
