package com.kbi.risk.application.service;

import com.kbi.risk.application.port.in.DecisionDetailsUseCase;
import com.kbi.risk.application.port.in.RegisterPolicyUseCase;
import com.kbi.risk.application.port.out.Decisions;
import com.kbi.risk.application.port.out.Policies;
import com.kbi.risk.application.port.out.UnitOfWork;
import com.kbi.risk.domain.Refusal;
import com.kbi.risk.domain.RefusedException;
import com.kbi.risk.domain.RiskDecision;
import com.kbi.risk.domain.RiskPolicy;
import java.util.UUID;

/** The details of decisions and the registration of the policy. */
public class DecisionService implements DecisionDetailsUseCase, RegisterPolicyUseCase {
  private final UnitOfWork unitOfWork;
  private final Decisions decisions;
  private final Policies policies;
  private final RiskPolicy policy;

  /** Creates the service from its collaborators. */
  public DecisionService(
      UnitOfWork unitOfWork, Decisions decisions, Policies policies, RiskPolicy policy) {
    this.unitOfWork = unitOfWork;
    this.decisions = decisions;
    this.policies = policies;
    this.policy = policy;
  }

  @Override
  public RiskDecision decision(UUID decisionId) {
    return unitOfWork
        .execute(() -> decisions.find(decisionId))
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  @Override
  public void register() {
    boolean accepted = unitOfWork.execute(() -> policies.register(policy));
    if (!accepted) {
      throw new IllegalStateException(
          "policy " + policy.version() + " is known with other content");
    }
  }
}
