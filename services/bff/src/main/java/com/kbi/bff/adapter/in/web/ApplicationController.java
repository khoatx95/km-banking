package com.kbi.bff.adapter.in.web;

import com.kbi.bff.application.port.in.ReadTextsUseCase;
import com.kbi.bff.domain.ConsentChoice;
import com.kbi.bff.domain.Step;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Pattern;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/** The steps of an application, each sent to onboarding with the app's step token. */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class ApplicationController {
  private final Relay relay;
  private final ReadTextsUseCase texts;
  private final JsonMapper json;

  ApplicationController(Relay relay, ReadTextsUseCase texts, JsonMapper json) {
    this.relay = relay;
    this.texts = texts;
    this.json = json;
  }

  @GetMapping
  ResponseEntity<byte[]> status(HttpServletRequest request, @PathVariable UUID applicationId) {
    return relay.json(Step.STATUS, request, null, null, applicationId);
  }

  @PostMapping(path = "/consents", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> consent(
      HttpServletRequest request,
      @PathVariable UUID applicationId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    Optional<ConsentChoice> choice = ConsentBody.read(json, body);
    texts.requireCurrent(request.getHeader(HttpHeaders.AUTHORIZATION), choice);
    // What was checked is sent on, not the bytes that came, which could be read in another way.
    byte[] checked = ConsentBody.write(json, choice.orElseThrow());
    return relay.json(Step.CONSENT, request, key, checked, applicationId);
  }

  @PostMapping(path = "/data", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> data(
      HttpServletRequest request,
      @PathVariable UUID applicationId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    return relay.json(Step.CUSTOMER_DATA, request, key, body, applicationId);
  }

  @PostMapping("/passkey-options")
  ResponseEntity<byte[]> passkeyOptions(
      HttpServletRequest request, @PathVariable UUID applicationId) {
    return relay.json(Step.PASSKEY_OPTIONS, request, null, null, applicationId);
  }

  @PostMapping(path = "/passkeys", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> passkey(
      HttpServletRequest request,
      @PathVariable UUID applicationId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    return relay.json(Step.PASSKEY, request, key, body, applicationId);
  }

  @PostMapping("/submissions")
  ResponseEntity<byte[]> submit(
      HttpServletRequest request,
      @PathVariable UUID applicationId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key) {
    return relay.json(Step.SUBMIT, request, key, null, applicationId);
  }

  @PostMapping(path = "/terms-acceptances", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> acceptTerms(
      HttpServletRequest request,
      @PathVariable UUID applicationId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key,
      @RequestBody byte[] body) {
    return relay.json(Step.ACCEPT_TERMS, request, key, body, applicationId);
  }

  @PostMapping("/cancellations")
  ResponseEntity<byte[]> cancel(
      HttpServletRequest request,
      @PathVariable UUID applicationId,
      @RequestHeader(Relay.KEY) @Pattern(regexp = Relay.KEY_FORMAT) String key) {
    return relay.json(Step.CANCEL, request, key, null, applicationId);
  }
}
