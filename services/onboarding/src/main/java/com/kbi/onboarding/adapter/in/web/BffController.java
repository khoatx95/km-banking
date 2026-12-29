package com.kbi.onboarding.adapter.in.web;

import com.kbi.onboarding.application.model.CodeSent;
import com.kbi.onboarding.application.model.StartRequest;
import com.kbi.onboarding.application.model.Started;
import com.kbi.onboarding.application.port.in.PhoneUseCase;
import com.kbi.onboarding.application.port.in.StartUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What happens before the customer has a token of their own; only the BFF calls it. */
@RestController
class BffController {
  private final PhoneUseCase phones;
  private final StartUseCase starts;

  BffController(PhoneUseCase phones, StartUseCase starts) {
    this.phones = phones;
    this.starts = starts;
  }

  @PostMapping("/v1/phone-verifications")
  @ResponseStatus(HttpStatus.CREATED)
  CodeSentResponse sendCode(@Valid @RequestBody PhoneNumberBody body) {
    CodeSent sent = phones.sendCode(body.phoneNumber());
    return new CodeSentResponse(sent.verificationId(), sent.expiresAt());
  }

  @PostMapping("/v1/phone-verifications/{verificationId}/attempts")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirmCode(@PathVariable UUID verificationId, @Valid @RequestBody CodeBody body) {
    phones.confirmCode(verificationId, body.code());
  }

  @PostMapping("/v1/applications")
  ResponseEntity<ApplicationResponse> start(
      @RequestHeader("Idempotency-Key") @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @Valid @RequestBody StartBody body) {
    Started started =
        starts.start(
            new StartRequest(
                body.phoneVerificationId(),
                body.deviceKey(),
                Boolean.TRUE.equals(body.replaceOpenApplication()),
                idempotencyKey));
    return ResponseEntity.status(started.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(ApplicationResponse.of(started.application()));
  }
}
