package com.kbi.application.adapter.in.web;

import com.kbi.application.domain.Consent;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

record RecoveryConsentResponse(
    UUID consentId, UUID recoveryId, String textVersion, Instant recordedAt) {
  static RecoveryConsentResponse of(Consent consent) {
    return new RecoveryConsentResponse(
        consent.id(),
        Objects.requireNonNull(consent.recoveryId()),
        consent.textVersion(),
        consent.recordedAt());
  }
}
