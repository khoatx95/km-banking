package com.kbi.bff.application.port.out;

import com.kbi.bff.domain.ConsentText;
import java.util.List;

/** The approved consent texts, one for each purpose. */
public interface ConsentCatalog {
  /** All of them. */
  List<ConsentText> current();

  /** The text of the consent to a recovery (PRD-005 FR-010). */
  ConsentText recovery();
}
