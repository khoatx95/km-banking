package com.kbi.bff.application.port.in;

import com.kbi.bff.domain.ConsentChoice;
import com.kbi.bff.domain.ConsentText;
import com.kbi.bff.domain.Terms;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** The texts that the app shows before the customer agrees to them. */
public interface ReadTextsUseCase {
  /** The terms to accept now, read with the customer's own proof. */
  Terms terms(String applicationId, @Nullable String authorization);

  /** The current consent texts. */
  List<ConsentText> consentTexts();

  /**
   * Refuses a consent to anything but a current text: nobody could prove later what the customer
   * agreed to.
   *
   * @param authorization the customer's own proof
   * @param choice what the app sent; empty when it cannot be read
   */
  void requireCurrent(@Nullable String authorization, Optional<ConsentChoice> choice);

  /** The text of the consent to a recovery. */
  ConsentText recoveryText();

  /** Refuses a recovery consent without the token or with another than the current version. */
  void requireCurrentRecovery(@Nullable String authorization, Optional<String> textVersion);
}
