package com.kbi.bff.application.port.out;

import com.kbi.bff.application.model.OwnerAnswer;
import com.kbi.bff.application.model.StepRequest;
import com.kbi.bff.domain.TermsReference;

/** The services that own the steps. Nothing is repeated here (SAD-004 Retries and breakers). */
public interface Owners {
  /** Sends the step with the proof it needs; a refusal of the owner is thrown. */
  OwnerAnswer send(StepRequest request);

  /** Which terms apply, asked with the customer's proof. */
  TermsReference currentTerms(String applicationId, String authorization);

  /** The text of one version of the terms, asked with the customer's proof. */
  byte[] termsText(String applicationId, String version, String authorization);
}
