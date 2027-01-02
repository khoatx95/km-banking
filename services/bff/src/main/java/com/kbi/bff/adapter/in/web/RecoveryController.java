package com.kbi.bff.adapter.in.web;

import com.kbi.bff.application.port.in.ReadTextsUseCase;
import com.kbi.bff.domain.Step;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Pattern;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/** The steps of the new device, with its recovery token. */
@RestController
@RequestMapping("/v1/recoveries/{recoveryId}")
class RecoveryController {
  private final Relay relay;
  private final ReadTextsUseCase texts;
  private final JsonMapper json;

  RecoveryController(Relay relay, ReadTextsUseCase texts, JsonMapper json) {
    this.relay = relay;
    this.texts = texts;
    this.json = json;
  }

  @GetMapping("/status")
  ResponseEntity<byte[]> status(HttpServletRequest request, @PathVariable UUID recoveryId) {
    return relay.json(Step.RECOVERY_STATUS, request, null, null, recoveryId);
  }

  @PostMapping("/passkey-options")
  ResponseEntity<byte[]> passkeyOptions(HttpServletRequest request, @PathVariable UUID recoveryId) {
    return relay.json(Step.RECOVERY_PASSKEY_OPTIONS, request, null, null, recoveryId);
  }

  @PostMapping(path = "/passkeys", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> passkey(
      HttpServletRequest request,
      @PathVariable UUID recoveryId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    return relay.json(Step.RECOVERY_PASSKEY, request, key, body, recoveryId);
  }

  @PostMapping(path = "/consents", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> consent(
      HttpServletRequest request,
      @PathVariable UUID recoveryId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    Optional<String> version = RecoveryConsentBody.read(json, body);
    texts.requireCurrentRecovery(request.getHeader(HttpHeaders.AUTHORIZATION), version);
    // What was checked is sent on, not the bytes that came, which could be read in another way.
    byte[] checked = RecoveryConsentBody.write(json, version.orElseThrow());
    return relay.json(Step.RECOVERY_CONSENT, request, key, checked, recoveryId);
  }

  @PostMapping("/submission")
  ResponseEntity<byte[]> submit(
      HttpServletRequest request,
      @PathVariable UUID recoveryId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key) {
    return relay.json(Step.RECOVERY_SUBMIT, request, key, null, recoveryId);
  }

  @PostMapping("/cancellation")
  ResponseEntity<byte[]> cancel(
      HttpServletRequest request,
      @PathVariable UUID recoveryId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key) {
    return relay.json(Step.RECOVERY_CANCEL, request, key, null, recoveryId);
  }

  @PutMapping(
      path = "/files/{fileId}",
      consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "application/json"})
  ResponseEntity<byte[]> upload(
      HttpServletRequest request,
      @PathVariable UUID recoveryId,
      @PathVariable UUID fileId,
      @RequestParam @Pattern(regexp = "[A-Z_]{1,40}") String kind)
      throws IOException {
    return relay.file(
        Step.RECOVERY_UPLOAD, request, List.of(recoveryId.toString(), fileId.toString(), kind));
  }

  @PutMapping(path = "/push-target", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> pushTarget(
      HttpServletRequest request, @PathVariable UUID recoveryId, @RequestBody byte[] body) {
    return relay.json(Step.RECOVERY_PUSH_TARGET, request, null, body, recoveryId);
  }
}
