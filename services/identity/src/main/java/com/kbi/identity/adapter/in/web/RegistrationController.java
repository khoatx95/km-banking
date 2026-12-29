package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.port.in.DeviceUseCase;
import com.kbi.identity.application.port.in.PasskeyUseCase;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Device binding and passkey registration, for onboarding (PRD-001 FR-017, FR-019). */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class RegistrationController {
  private final DeviceUseCase devices;
  private final PasskeyUseCase passkeys;

  RegistrationController(DeviceUseCase devices, PasskeyUseCase passkeys) {
    this.devices = devices;
    this.passkeys = passkeys;
  }

  @PutMapping("/device-binding")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void bind(@PathVariable UUID applicationId, @Valid @RequestBody DeviceBindingBody body) {
    devices.bind(applicationId, body.subjectId(), body.deviceKey());
  }

  @PostMapping(path = "/passkey-options", produces = MediaType.APPLICATION_JSON_VALUE)
  String options(@PathVariable UUID applicationId) {
    return passkeys.options(applicationId);
  }

  // The answer of the authenticator goes to the WebAuthn library as it came.
  @PostMapping(path = "/passkeys", consumes = MediaType.APPLICATION_JSON_VALUE)
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void register(@PathVariable UUID applicationId, @RequestBody String credential) {
    passkeys.register(applicationId, credential);
  }
}
