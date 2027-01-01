package com.kbi.risk.adapter.in.web;

import com.kbi.risk.domain.EkycFacts;
import com.kbi.risk.domain.Facts;
import com.kbi.risk.domain.RiskDecision;
import com.kbi.risk.domain.ScreeningFacts;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A decision with what it was decided from: codes and scores, never data of a person. */
record DecisionResponse(
    UUID decisionId,
    UUID applicationId,
    String outcome,
    int score,
    List<String> reasonCodes,
    Instant decidedAt,
    String policyVersion,
    Inputs inputs) {
  /** The facts that the rules read. */
  record Inputs(@Nullable EkycFacts ekyc, @Nullable ScreeningFacts screening, String simOwner) {
    static Inputs of(Facts facts) {
      return new Inputs(facts.ekyc(), facts.screening(), facts.simOwner().name());
    }
  }

  static DecisionResponse of(RiskDecision decision) {
    var verdict = decision.verdict();
    return new DecisionResponse(
        decision.decisionId(),
        decision.applicationId(),
        verdict.outcome().name(),
        verdict.score(),
        verdict.reasonCodes(),
        decision.decidedAt(),
        decision.policyVersion(),
        Inputs.of(decision.facts()));
  }
}
