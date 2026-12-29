package com.kbi.onboarding.domain;

import java.util.HashSet;
import java.util.Set;

/** What the customer has done while the application is a draft. */
public record Steps(Set<String> consents, boolean passkeyRegistered) {
  /** The consents that a submission needs (PRD-001 FR-014). */
  public static final Set<String> REQUIRED_CONSENTS =
      Set.of("DATA_PROCESSING", "IDENTITY_DOCUMENT", "BIOMETRIC", "NATIONAL_ID_DATA");

  /** Keeps an unchangeable copy of the consents. */
  public Steps {
    consents = Set.copyOf(consents);
  }

  /** Nothing done. */
  public static Steps none() {
    return new Steps(Set.of(), false);
  }

  /** With the consent of the purpose recorded. */
  public Steps consented(String purpose) {
    Set<String> more = new HashSet<>(consents);
    more.add(purpose);
    return new Steps(more, passkeyRegistered);
  }

  /** With the passkey registered. */
  public Steps withPasskey() {
    return new Steps(consents, true);
  }

  /** Whether the application may be submitted. */
  public boolean complete() {
    return passkeyRegistered && consents.containsAll(REQUIRED_CONSENTS);
  }
}
