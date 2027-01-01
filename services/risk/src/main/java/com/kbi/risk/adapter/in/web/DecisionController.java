package com.kbi.risk.adapter.in.web;

import com.kbi.risk.application.port.in.DecisionDetailsUseCase;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The details of a decision, for reviewers (SAD-001 REST). */
@RestController
class DecisionController {
  private final DecisionDetailsUseCase decisions;

  DecisionController(DecisionDetailsUseCase decisions) {
    this.decisions = decisions;
  }

  @GetMapping("/v1/decisions/{decisionId}")
  DecisionResponse decision(@PathVariable UUID decisionId) {
    return DecisionResponse.of(decisions.decision(decisionId));
  }
}
