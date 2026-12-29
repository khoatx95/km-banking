package com.kbi.application.adapter.in.web;

import com.kbi.application.application.model.Recorded;
import com.kbi.application.application.port.in.ConsentUseCase;
import com.kbi.application.domain.Consent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Consent of an application. */
@RestController
@RequestMapping("/v1/applications/{applicationId}/consents")
class ConsentController {
  private final ConsentUseCase consents;

  ConsentController(ConsentUseCase consents) {
    this.consents = consents;
  }

  @PostMapping
  ResponseEntity<ConsentResponse> record(
      @PathVariable UUID applicationId,
      @RequestHeader("Idempotency-Key") @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @Valid @RequestBody ConsentBody body,
      @AuthenticationPrincipal Jwt caller) {
    Recorded<Consent> recorded =
        consents.record(
            applicationId,
            body.purpose(),
            body.textVersion(),
            Requests.client(caller),
            idempotencyKey);
    return ResponseEntity.status(recorded.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(ConsentResponse.of(recorded.value()));
  }

  @GetMapping
  ConsentPageResponse list(
      @PathVariable UUID applicationId,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
    return ConsentPageResponse.of(consents.list(applicationId, cursor, limit));
  }
}
