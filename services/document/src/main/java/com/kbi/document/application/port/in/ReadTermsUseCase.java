package com.kbi.document.application.port.in;

import com.kbi.document.domain.Terms;

/** The text of the terms that a customer reads before accepting them (PRD-004 FR-008). */
public interface ReadTermsUseCase {
  /** The approved version; a version that the service does not hold is refused as unknown. */
  Terms terms(String version);
}
