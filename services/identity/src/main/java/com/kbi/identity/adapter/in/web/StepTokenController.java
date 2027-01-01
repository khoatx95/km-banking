package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.model.StepToken;
import com.kbi.identity.application.port.in.DeviceUseCase;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The challenge and the step token, for the BFF (PRD-001 FR-012, FR-017). */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class StepTokenController {
  private final DeviceUseCase devices;

  StepTokenController(DeviceUseCase devices) {
    this.devices = devices;
  }

  @PostMapping("/challenges")
  @ResponseStatus(HttpStatus.CREATED)
  ChallengeResponse challenge(@PathVariable UUID applicationId) {
    var challenge = devices.challenge(applicationId);
    return new ChallengeResponse(challenge.id(), challenge.value(), challenge.expiresAt());
  }

  @PostMapping("/step-tokens")
  @ResponseStatus(HttpStatus.CREATED)
  StepToken token(@PathVariable UUID applicationId, @Valid @RequestBody SignatureBody body) {
    return devices.stepToken(applicationId, body.challengeId(), body.signature());
  }
}
