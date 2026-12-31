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

/** The five steps before the app has a step token; bff sends them with its own token. */
@RestController
@RequestMapping("/v1")
class StartController {
  private final Relay relay;

  StartController(Relay relay) {
    this.relay = relay;
  }

  @PostMapping(path = "/phone-verifications", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> sendCode(HttpServletRequest request, @RequestBody byte[] body) {
    return relay.json(Step.SEND_CODE, request, null, body);
  }

  @PostMapping(
      path = "/phone-verifications/{verificationId}/attempts",
      consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> confirmCode(
      HttpServletRequest request, @PathVariable UUID verificationId, @RequestBody byte[] body) {
    return relay.json(Step.CONFIRM_CODE, request, null, body, verificationId);
  }

  @PostMapping(path = "/applications", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> start(
      HttpServletRequest request,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    return relay.json(Step.START, request, key, body);
  }

  @PostMapping("/applications/{applicationId}/challenges")
  ResponseEntity<byte[]> challenge(HttpServletRequest request, @PathVariable UUID applicationId) {
    return relay.json(Step.CHALLENGE, request, null, null, applicationId);
  }

  @PostMapping(
      path = "/applications/{applicationId}/step-tokens",
      consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> stepToken(
      HttpServletRequest request, @PathVariable UUID applicationId, @RequestBody byte[] body) {
    return relay.json(Step.STEP_TOKEN, request, null, body, applicationId);
  }
}
