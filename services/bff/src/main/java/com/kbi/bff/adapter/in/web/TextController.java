package com.kbi.bff.adapter.in.web;

import com.kbi.bff.application.port.in.ReadTextsUseCase;
import com.kbi.bff.domain.ConsentText;
import com.kbi.bff.domain.Terms;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The texts that the app shows before the customer agrees (PRD-004 FR-008). */
@RestController
@RequestMapping("/v1")
class TextController {
  private final ReadTextsUseCase texts;

  TextController(ReadTextsUseCase texts) {
    this.texts = texts;
  }

  record ConsentResponse(String purpose, String version, String digest, String text) {
    static ConsentResponse of(ConsentText consent) {
      return new ConsentResponse(
          consent.purpose().name(), consent.version(), consent.digest(), consent.text());
    }
  }

  record ConsentResponses(List<ConsentResponse> texts) {}

  record RecoveryText(String version, String digest, String text) {}

  @GetMapping("/consent-texts")
  ConsentResponses consentTexts() {
    return new ConsentResponses(texts.consentTexts().stream().map(ConsentResponse::of).toList());
  }

  @GetMapping("/recovery-consent-text")
  RecoveryText recoveryConsentText() {
    var consent = texts.recoveryText();
    return new RecoveryText(consent.version(), consent.digest(), consent.text());
  }

  @GetMapping("/applications/{applicationId}/terms")
  Terms terms(
      @PathVariable UUID applicationId,
      @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false)
          @Nullable String authorization) {
    return texts.terms(applicationId.toString(), authorization);
  }
}
