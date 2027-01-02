package com.kbi.bff.application.service;

import com.kbi.bff.application.port.in.ReadTextsUseCase;
import com.kbi.bff.application.port.out.ConsentCatalog;
import com.kbi.bff.application.port.out.Owners;
import com.kbi.bff.application.port.out.Signals;
import com.kbi.bff.domain.ConsentChoice;
import com.kbi.bff.domain.ConsentText;
import com.kbi.bff.domain.Refusal;
import com.kbi.bff.domain.RefusedException;
import com.kbi.bff.domain.Terms;
import com.kbi.bff.domain.TermsReference;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Returns the terms only as they will be signed, and the approved consent texts. */
public class TextService implements ReadTextsUseCase {
  private final Owners owners;
  private final ConsentCatalog consents;
  private final Signals signals;

  /** Creates the service. */
  public TextService(Owners owners, ConsentCatalog consents, Signals signals) {
    this.owners = owners;
    this.consents = consents;
    this.signals = signals;
  }

  @Override
  public Terms terms(String applicationId, @Nullable String authorization) {
    String proof = CustomerProof.require(authorization);
    TermsReference reference = owners.currentTerms(applicationId, proof);
    byte[] content = owners.termsText(applicationId, reference.version(), proof);
    return Terms.of(reference, content)
        .orElseThrow(() -> {
          signals.termsDiffer();
          return new RefusedException(Refusal.UNAVAILABLE);
        });
  }

  @Override
  public List<ConsentText> consentTexts() {
    return consents.current();
  }

  @Override
  public void requireCurrent(@Nullable String authorization, Optional<ConsentChoice> choice) {
    CustomerProof.require(authorization);
    ConsentChoice made = choice.orElseThrow(() -> new RefusedException(Refusal.INVALID));
    if (consents.current().stream().noneMatch(made::names)) {
      throw new RefusedException(Refusal.TEXT_NOT_CURRENT);
    }
  }

  @Override
  public ConsentText recoveryText() {
    return consents.recovery();
  }

  @Override
  public void requireCurrentRecovery(@Nullable String authorization, Optional<String> textVersion) {
    CustomerProof.require(authorization);
    String version = textVersion.orElseThrow(() -> new RefusedException(Refusal.INVALID));
    if (!consents.recovery().version().equals(version)) {
      throw new RefusedException(Refusal.TEXT_NOT_CURRENT);
    }
  }
}
