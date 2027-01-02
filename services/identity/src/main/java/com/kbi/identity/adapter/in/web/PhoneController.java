package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.model.CodeSent;
import com.kbi.identity.application.port.in.PhoneUseCase;
import com.kbi.identity.domain.VerificationPurpose;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Phone verification, for onboarding (PRD-001 FR-016). */
@RestController
@RequestMapping("/v1/phone-verifications")
class PhoneController {
  private final PhoneUseCase phones;

  PhoneController(PhoneUseCase phones) {
    this.phones = phones;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  CodeSent send(@Valid @RequestBody PhoneNumberBody body) {
    return phones.send(body.phoneNumber(), VerificationPurpose.ONBOARDING);
  }

  @PostMapping("/{verificationId}/attempts")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirm(@PathVariable UUID verificationId, @Valid @RequestBody CodeBody body) {
    phones.confirm(verificationId, body.code(), VerificationPurpose.ONBOARDING);
  }

  @GetMapping("/{verificationId}")
  VerificationResponse verification(@PathVariable UUID verificationId) {
    return new VerificationResponse(phones.subjectOf(verificationId));
  }
}
