package com.kbi.integration.adapter.in.web;

import com.kbi.integration.application.port.in.CallbackUseCase;
import com.kbi.integration.domain.UnknownSigningException;
import io.github.resilience4j.ratelimiter.RateLimiter;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The only endpoint that takes a provider's signature instead of a service token. The signature is
 * checked over the body as it arrived, before the body is read (PRD-002 FR-019).
 */
@RestController
class CallbackController {
  private static final Pattern KEY = Pattern.compile(Requests.KEY);

  private final CallbackUseCase callbacks;
  private final RateLimiter limit;
  private final JsonMapper json;

  CallbackController(CallbackUseCase callbacks, RateLimiter callbackLimit, JsonMapper json) {
    this.callbacks = callbacks;
    this.limit = callbackLimit;
    this.json = json;
  }

  @PostMapping("/v1/callbacks/e-signature")
  ResponseEntity<Void> signature(
      @RequestHeader("X-Provider-Timestamp") String timestamp,
      @RequestHeader("X-Provider-Signature") String signature,
      @RequestBody byte[] body) {
    if (!limit.acquirePermission()) {
      return refused("rate", HttpStatus.TOO_MANY_REQUESTS);
    }
    if (!callbacks.authentic(timestamp, body, signature)) {
      return refused("signature", HttpStatus.UNAUTHORIZED);
    }
    Signing signing = signing(body);
    if (signing == null) {
      return refused("invalid", HttpStatus.BAD_REQUEST);
    }
    try {
      callbacks.signingCompleted(signing.callbackId(), signing.reference(), signing.signed());
    } catch (UnknownSigningException unknown) {
      callbacks.refused("unknown");
      throw unknown;
    }
    return ResponseEntity.noContent().build();
  }

  /** What a callback says, or null when it does not say it as agreed. */
  private @Nullable Signing signing(byte[] body) {
    JsonNode callback;
    try {
      callback = json.readTree(body);
    } catch (JacksonException broken) {
      return null;
    }
    String id = callback.path("callbackId").asString("");
    String reference = callback.path("signingReference").asString("");
    String status = callback.path("status").asString("");
    if (!KEY.matcher(id).matches()
        || !KEY.matcher(reference).matches()
        || !(status.equals("SIGNED") || status.equals("REFUSED"))) {
      return null;
    }
    return new Signing(id, reference, status.equals("SIGNED"));
  }

  private record Signing(String callbackId, String reference, boolean signed) {}

  private ResponseEntity<Void> refused(String reason, HttpStatus status) {
    callbacks.refused(reason);
    return ResponseEntity.status(status).build();
  }
}
