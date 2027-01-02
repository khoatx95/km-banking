package com.kbi.notification.adapter.in.web;

import com.kbi.notification.application.port.in.RecoveryUseCase;
import com.kbi.notification.domain.Refusal;
import com.kbi.notification.domain.RefusedException;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Where the new device of a recovery takes push messages, with its recovery token. */
@RestController
class RecoveryPushTargetController {
  private final RecoveryUseCase recoveries;

  RecoveryPushTargetController(RecoveryUseCase recoveries) {
    this.recoveries = recoveries;
  }

  @PutMapping("/v1/recoveries/{recoveryId}/push-target")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void pushTarget(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID recoveryId,
      @Valid @RequestBody PushTargetBody body) {
    if (!recoveryId.toString().equals(token.getClaimAsString("rec"))) {
      throw new RefusedException(Refusal.UNKNOWN);
    }
    recoveries.pushTarget(recoveryId, body.deviceToken());
  }
}
