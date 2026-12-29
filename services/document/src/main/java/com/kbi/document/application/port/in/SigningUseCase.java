package com.kbi.document.application.port.in;

import com.kbi.document.application.model.Delivery;
import java.util.UUID;

/** The signing of the terms and the voiding of a signature (PRD-001 FR-022, FR-010). */
public interface SigningUseCase {
  /** Has the customer sign the version of the terms that they saw. */
  void requested(Delivery delivery, UUID commandId, String termsVersion, String termsDigest);

  /** The provider says whether the customer signed. */
  void completed(Delivery delivery, UUID operationId, boolean signed);

  /** Marks the signed terms of the application as void. */
  void voidRequested(Delivery delivery, UUID commandId);

  /** Stores what is signed but not stored yet; returns how many were finished. */
  int finishConfirmed();
}
