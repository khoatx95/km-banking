package com.kbi.screening.adapter.in.web;

import com.kbi.screening.application.port.in.CheckDetailsUseCase;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The details of a check, for the risk rules and reviewers (SAD-001 REST). */
@RestController
class CheckController {
  private final CheckDetailsUseCase checks;

  CheckController(CheckDetailsUseCase checks) {
    this.checks = checks;
  }

  @GetMapping("/v1/checks/{checkId}")
  CheckResponse check(@PathVariable UUID checkId) {
    return CheckResponse.of(checks.check(checkId));
  }
}
