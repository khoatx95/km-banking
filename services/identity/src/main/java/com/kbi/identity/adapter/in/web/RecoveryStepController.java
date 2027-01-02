package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.model.RecoveryView;
import com.kbi.identity.application.port.in.RecoveryPasskeyUseCase;
import com.kbi.identity.application.port.in.RecoveryStepUseCase;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The steps of the new device, which carries the token of exactly this recovery (FR-007). */
@RestController
@RequestMapping("/v1/recoveries/{recoveryId}")
class RecoveryStepController {
  private final RecoveryStepUseCase steps;
  private final RecoveryPasskeyUseCase passkeys;

  RecoveryStepController(RecoveryStepUseCase steps, RecoveryPasskeyUseCase passkeys) {
    this.steps = steps;
    this.passkeys = passkeys;
  }

  @GetMapping("/status")
  RecoveryView status(@AuthenticationPrincipal Jwt token, @PathVariable UUID recoveryId) {
    return steps.status(own(token, recoveryId));
  }

  @PostMapping(path = "/passkey-options", produces = MediaType.APPLICATION_JSON_VALUE)
  String options(@AuthenticationPrincipal Jwt token, @PathVariable UUID recoveryId) {
    return passkeys.passkeyOptions(own(token, recoveryId));
  }

  // The answer of the authenticator goes to the WebAuthn library as it came.
  @PostMapping(path = "/passkeys", consumes = MediaType.APPLICATION_JSON_VALUE)
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void register(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID recoveryId,
      @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{1,100}") String key,
      @RequestBody String credential) {
    passkeys.registerPasskey(own(token, recoveryId), key, credential);
  }

  @PostMapping("/consents")
  RecoveryView consent(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID recoveryId,
      @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{1,100}") String key,
      @Valid @RequestBody RecoveryConsentBody body) {
    return steps.consent(own(token, recoveryId), key, body.textVersion());
  }

  @PostMapping("/submission")
  RecoveryView submit(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID recoveryId,
      @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{1,100}") String key) {
    return steps.submit(own(token, recoveryId), key);
  }

  @PostMapping("/cancellation")
  RecoveryView cancel(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID recoveryId,
      @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{1,100}") String key) {
    return steps.cancel(own(token, recoveryId), key);
  }

  /** A token of another recovery finds nothing here. */
  private static UUID own(Jwt token, UUID recoveryId) {
    if (!recoveryId.toString().equals(token.getClaimAsString("rec"))) {
      throw new RefusedException(Refusal.UNKNOWN);
    }
    return recoveryId;
  }
}
