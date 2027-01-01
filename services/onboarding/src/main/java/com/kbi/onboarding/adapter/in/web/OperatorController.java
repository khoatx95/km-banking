package com.kbi.onboarding.adapter.in.web;

import com.kbi.onboarding.application.port.in.OperatorUseCase;
import java.security.Principal;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The operator's actions on an application in manual recovery. */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class OperatorController {
  private final OperatorUseCase operators;

  OperatorController(OperatorUseCase operators) {
    this.operators = operators;
  }

  @PostMapping("/retries")
  ApplicationResponse retry(@PathVariable UUID applicationId, Principal operator) {
    return ApplicationResponse.of(operators.retry(applicationId, operator.getName()));
  }

  @PostMapping("/abandonments")
  ApplicationResponse abandon(@PathVariable UUID applicationId, Principal operator) {
    return ApplicationResponse.of(operators.abandon(applicationId, operator.getName()));
  }
}
