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

/** A recovery or suspension before the app has a token of it (SAD-005 API for the app). */
@RestController
@RequestMapping("/v1")
class RecoveryStartController {
  private final Relay relay;

  RecoveryStartController(Relay relay) {
    this.relay = relay;
  }

  @PostMapping(path = "/recovery-verifications", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> sendCode(HttpServletRequest request, @RequestBody byte[] body) {
    return relay.json(Step.SEND_RECOVERY_CODE, request, null, body);
  }

  @PostMapping(
      path = "/recovery-verifications/{verificationId}/attempts",
      consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> confirmCode(
      HttpServletRequest request, @PathVariable UUID verificationId, @RequestBody byte[] body) {
    return relay.json(Step.CONFIRM_RECOVERY_CODE, request, null, body, verificationId);
  }

  @PostMapping(path = "/credential-suspensions", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> suspend(
      HttpServletRequest request,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    return relay.json(Step.SUSPEND, request, key, body);
  }

  @PostMapping(path = "/recoveries", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> start(
      HttpServletRequest request,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    return relay.json(Step.START_RECOVERY, request, key, body);
  }

  @PostMapping("/recoveries/{recoveryId}/challenges")
  ResponseEntity<byte[]> challenge(HttpServletRequest request, @PathVariable UUID recoveryId) {
    return relay.json(Step.RECOVERY_CHALLENGE, request, null, null, recoveryId);
  }

  @PostMapping(
      path = "/recoveries/{recoveryId}/tokens",
      consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> token(
      HttpServletRequest request, @PathVariable UUID recoveryId, @RequestBody byte[] body) {
    return relay.json(Step.RECOVERY_TOKEN, request, null, body, recoveryId);
  }
}
