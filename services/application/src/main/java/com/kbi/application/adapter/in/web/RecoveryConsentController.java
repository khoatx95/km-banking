package com.kbi.application.adapter.in.web;

import com.kbi.application.application.model.Recorded;
import com.kbi.application.application.port.in.ConsentUseCase;
import com.kbi.application.domain.Consent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Consent to one recovery of credentials, which identity records (PRD-005 FR-010). */
@RestController
class RecoveryConsentController {
  private final ConsentUseCase consents;

  RecoveryConsentController(ConsentUseCase consents) {
    this.consents = consents;
  }

  @PostMapping("/v1/applications/{applicationId}/recovery-consents")
  ResponseEntity<RecoveryConsentResponse> record(
      @PathVariable UUID applicationId,
      @RequestHeader("Idempotency-Key") @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @Valid @RequestBody RecoveryConsentBody body,
      @AuthenticationPrincipal Jwt caller) {
    Recorded<Consent> recorded =
        consents.recordForRecovery(
            applicationId,
            body.recoveryId(),
            body.textVersion(),
            Requests.client(caller),
            idempotencyKey);
    return ResponseEntity.status(recorded.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(RecoveryConsentResponse.of(recorded.value()));
  }
}
