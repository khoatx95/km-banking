package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.model.CodeSent;
import com.kbi.identity.application.port.in.PhoneUseCase;
import com.kbi.identity.domain.VerificationPurpose;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Phone verification for a suspension or a recovery (PRD-005 FR-001, FR-005). */
@RestController
@RequestMapping("/v1/recovery-verifications")
class RecoveryVerificationController {
  private final PhoneUseCase phones;

  RecoveryVerificationController(PhoneUseCase phones) {
    this.phones = phones;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  CodeSent send(@Valid @RequestBody PhoneNumberBody body) {
    return phones.send(body.phoneNumber(), VerificationPurpose.RECOVERY);
  }

  @PostMapping("/{verificationId}/attempts")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirm(@PathVariable UUID verificationId, @Valid @RequestBody CodeBody body) {
    phones.confirm(verificationId, body.code(), VerificationPurpose.RECOVERY);
  }
}
