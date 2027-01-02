package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.port.in.SupportObjectionUseCase;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** An objection of a caller, recorded by support (PRD-005 FR-017). */
@RestController
class SupportObjectionController {
  private final SupportObjectionUseCase objections;

  SupportObjectionController(SupportObjectionUseCase objections) {
    this.objections = objections;
  }

  @PostMapping("/v1/support-objections")
  SupportAnswer object(Principal staff, @Valid @RequestBody ObjectionBody body) {
    boolean done = objections.objectByNumber(body.phoneNumber(), staff.getName());
    return new SupportAnswer(done ? "DONE" : "NO_ACCOUNT");
  }
}
