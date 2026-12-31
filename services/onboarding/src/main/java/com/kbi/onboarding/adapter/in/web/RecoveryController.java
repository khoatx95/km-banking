package com.kbi.onboarding.adapter.in.web;

import com.kbi.onboarding.application.port.in.OperatorUseCase;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The list of the applications that wait for an operator (PRD-004 FR-018). */
@RestController
@RequestMapping("/v1/applications")
class RecoveryController {
  private final OperatorUseCase operators;

  RecoveryController(OperatorUseCase operators) {
    this.operators = operators;
  }

  @GetMapping
  RecoveryListResponse waiting(
      @RequestParam @Pattern(regexp = "MANUAL_RECOVERY") String status,
      @RequestParam(required = false) @Nullable @Pattern(regexp = RecoveryListResponse.CURSOR)
          String cursor,
      @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
    return RecoveryListResponse.of(operators.waiting(RecoveryListResponse.position(cursor), limit));
  }
}
