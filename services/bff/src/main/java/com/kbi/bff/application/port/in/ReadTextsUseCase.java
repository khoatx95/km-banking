package com.kbi.bff.application.port.in;

import com.kbi.bff.domain.ConsentText;
import com.kbi.bff.domain.Terms;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The texts that the app shows before the customer agrees to them. */
public interface ReadTextsUseCase {
  /** The terms to accept now, read with the customer's own proof. */
  Terms terms(String applicationId, @Nullable String authorization);

  /** The current consent texts. */
  List<ConsentText> consentTexts();
}
