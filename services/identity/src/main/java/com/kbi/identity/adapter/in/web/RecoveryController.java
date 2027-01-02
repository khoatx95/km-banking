package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.model.RecoveryView;
import com.kbi.identity.application.model.StepToken;
import com.kbi.identity.application.port.in.RecoveryAccessUseCase;
import com.kbi.identity.application.port.in.RecoveryStartUseCase;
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

/** Starting a recovery and getting its token, for the BFF. */
@RestController
@RequestMapping("/v1/recoveries")
class RecoveryController {
  private final RecoveryStartUseCase starts;
  private final RecoveryAccessUseCase access;

  RecoveryController(RecoveryStartUseCase starts, RecoveryAccessUseCase access) {
    this.starts = starts;
    this.access = access;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  RecoveryView start(
      @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{1,100}") String key,
      @Valid @RequestBody RecoveryStartBody body) {
    return starts.start(body.verificationId(), key, body.deviceKey());
  }

  @PostMapping("/{recoveryId}/challenges")
  @ResponseStatus(HttpStatus.CREATED)
  ChallengeResponse challenge(@PathVariable UUID recoveryId) {
    var challenge = access.challenge(recoveryId);
    return new ChallengeResponse(challenge.id(), challenge.value(), challenge.expiresAt());
  }

  @PostMapping("/{recoveryId}/tokens")
  @ResponseStatus(HttpStatus.CREATED)
  StepToken token(@PathVariable UUID recoveryId, @Valid @RequestBody SignatureBody body) {
    return access.token(recoveryId, body.challengeId(), body.signature());
  }
}
