package com.kbi.bff.adapter.in.web;

import com.kbi.bff.domain.Step;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** An earlier credential, whose signature is the proof: confirming, objecting and signing in. */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class OldDeviceController {
  private final Relay relay;

  OldDeviceController(Relay relay) {
    this.relay = relay;
  }

  @PostMapping(path = "/recovery-challenges", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> challenge(
      HttpServletRequest request, @PathVariable UUID applicationId, @RequestBody byte[] body) {
    return relay.json(Step.OLD_DEVICE_CHALLENGE, request, null, body, applicationId);
  }

  @PostMapping(path = "/recovery-confirmations", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> confirm(
      HttpServletRequest request,
      @PathVariable UUID applicationId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    return relay.json(Step.RECOVERY_CONFIRMATION, request, key, body, applicationId);
  }

  @PostMapping(path = "/recovery-objections", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> object(
      HttpServletRequest request,
      @PathVariable UUID applicationId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    return relay.json(Step.RECOVERY_OBJECTION, request, key, body, applicationId);
  }

  @PostMapping("/authentication-challenges")
  ResponseEntity<byte[]> authenticationChallenge(
      HttpServletRequest request, @PathVariable UUID applicationId) {
    return relay.json(Step.AUTHENTICATION_CHALLENGE, request, null, null, applicationId);
  }

  @PostMapping(path = "/authentications", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> authenticate(
      HttpServletRequest request, @PathVariable UUID applicationId, @RequestBody byte[] body) {
    return relay.json(Step.AUTHENTICATION, request, null, body, applicationId);
  }
}
