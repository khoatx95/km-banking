package com.kbi.application.adapter.in.web;

import com.kbi.application.domain.Consent;
import java.time.Instant;
import java.util.UUID;

record ConsentResponse(UUID consentId, String purpose, String textVersion, Instant recordedAt) {
  static ConsentResponse of(Consent consent) {
    return new ConsentResponse(
        consent.id(), consent.purpose().name(), consent.textVersion(), consent.recordedAt());
  }
}
