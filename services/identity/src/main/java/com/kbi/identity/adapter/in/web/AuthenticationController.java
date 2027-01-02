package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.port.in.AuthenticationUseCase;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/** The check of an authentication with the passkey and the device key (PRD-005 FR-022). */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class AuthenticationController {
  private final AuthenticationUseCase authentications;
  private final JsonMapper json;

  AuthenticationController(AuthenticationUseCase authentications, JsonMapper json) {
    this.authentications = authentications;
    this.json = json;
  }

  @PostMapping("/authentication-challenges")
  @ResponseStatus(HttpStatus.CREATED)
  ChallengeResponse challenge(@PathVariable UUID applicationId) {
    var challenge = authentications.authenticationChallenge(applicationId);
    return new ChallengeResponse(challenge.id(), challenge.value(), challenge.expiresAt());
  }

  @PostMapping("/authentications")
  AuthenticationAnswer check(
      @PathVariable UUID applicationId, @Valid @RequestBody AuthenticationBody body) {
    boolean accepted =
        authentications.authenticate(
            applicationId,
            body.challengeId(),
            json.writeValueAsString(body.assertion()),
            body.signature());
    return new AuthenticationAnswer(accepted ? "ACCEPTED" : "REFUSED");
  }
}
