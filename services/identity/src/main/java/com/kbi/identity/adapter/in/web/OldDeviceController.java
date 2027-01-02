package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.model.Proof;
import com.kbi.identity.application.port.in.OldDeviceUseCase;
import com.kbi.identity.domain.RecoveryChallenge;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/** Confirming or objecting with an earlier credential, for the BFF. */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class OldDeviceController {
  private final OldDeviceUseCase devices;
  private final JsonMapper json;

  OldDeviceController(OldDeviceUseCase devices, JsonMapper json) {
    this.devices = devices;
    this.json = json;
  }

  @PostMapping("/recovery-challenges")
  @ResponseStatus(HttpStatus.CREATED)
  OldDeviceChallengeResponse challenge(
      @PathVariable UUID applicationId, @Valid @RequestBody RecoveryChallengeBody body) {
    var given = devices.challenge(applicationId, RecoveryChallenge.Purpose.valueOf(body.purpose()));
    return new OldDeviceChallengeResponse(
        given.recoveryId(), given.challengeId(), given.challenge(), given.expiresAt());
  }

  @PostMapping("/recovery-confirmations")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirm(
      @PathVariable UUID applicationId,
      @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{1,100}") String key,
      @Valid @RequestBody RecoveryProofBody body) {
    devices.confirm(applicationId, key, body.challengeId(), proof(body));
  }

  @PostMapping("/recovery-objections")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void object(
      @PathVariable UUID applicationId,
      @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{1,100}") String key,
      @Valid @RequestBody RecoveryProofBody body) {
    devices.object(applicationId, key, body.challengeId(), proof(body));
  }

  private Proof proof(RecoveryProofBody body) {
    var assertion = body.assertion();
    return new Proof(
        body.signature(), assertion == null ? null : json.writeValueAsString(assertion));
  }
}
