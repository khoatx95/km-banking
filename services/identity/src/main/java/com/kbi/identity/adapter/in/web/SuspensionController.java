package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.port.in.SuspensionUseCase;
import com.kbi.identity.domain.SupportReason;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Suspends credentials; there is no operation that ends a suspension (PRD-005 FR-004). */
@RestController
class SuspensionController {
  private final SuspensionUseCase suspensions;

  SuspensionController(SuspensionUseCase suspensions) {
    this.suspensions = suspensions;
  }

  @PostMapping("/v1/credential-suspensions")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void suspendOwn(
      @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{1,100}") String key,
      @Valid @RequestBody VerificationBody body) {
    suspensions.suspendOwn(body.verificationId(), key);
  }

  @PostMapping("/v1/support-suspensions")
  SupportAnswer suspendByNumber(Principal staff, @Valid @RequestBody SupportSuspensionBody body) {
    boolean done =
        suspensions.suspendByNumber(
            body.phoneNumber(), SupportReason.valueOf(body.reasonCode()), staff.getName());
    return new SupportAnswer(done ? "DONE" : "NO_ACCOUNT");
  }
}
