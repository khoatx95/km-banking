package com.kbi.notification.adapter.in.web;

import com.kbi.notification.application.port.in.ReceiptUseCase;
import com.kbi.notification.domain.Refusal;
import com.kbi.notification.domain.RefusedException;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What the customer's app tells about push messages, with its step token. */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class MessageController {
  private final ReceiptUseCase receipts;

  MessageController(ReceiptUseCase receipts) {
    this.receipts = receipts;
  }

  @PostMapping("/messages/{messageId}/receipt")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void received(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID applicationId,
      @PathVariable UUID messageId) {
    own(token, applicationId);
    receipts.received(applicationId, messageId);
  }

  @PutMapping("/push-target")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void pushTarget(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID applicationId,
      @Valid @RequestBody PushTargetBody body) {
    own(token, applicationId);
    receipts.pushTarget(applicationId, body.deviceToken());
  }

  /** The step token names one application; any other is as if it did not exist (FR-012). */
  private static void own(Jwt token, UUID applicationId) {
    if (!applicationId.toString().equals(token.getClaimAsString("app"))) {
      throw new RefusedException(Refusal.UNKNOWN);
    }
  }
}
