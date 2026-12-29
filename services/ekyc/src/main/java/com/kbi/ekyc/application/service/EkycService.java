package com.kbi.ekyc.application.service;

import com.kbi.ekyc.application.port.in.CheckDetailsUseCase;
import com.kbi.ekyc.application.port.in.RegisterPolicyUseCase;
import com.kbi.ekyc.application.port.out.Checks;
import com.kbi.ekyc.application.port.out.Policies;
import com.kbi.ekyc.application.port.out.UnitOfWork;
import com.kbi.ekyc.domain.EkycCheck;
import com.kbi.ekyc.domain.EkycPolicy;
import com.kbi.ekyc.domain.Refusal;
import com.kbi.ekyc.domain.RefusedException;
import java.util.UUID;

/** The stored checks and the policy that they are made with. */
public class EkycService implements CheckDetailsUseCase, RegisterPolicyUseCase {
  private final UnitOfWork unitOfWork;
  private final Checks checks;
  private final Policies policies;
  private final EkycPolicy policy;

  /** Creates the service from its collaborators. */
  public EkycService(UnitOfWork unitOfWork, Checks checks, Policies policies, EkycPolicy policy) {
    this.unitOfWork = unitOfWork;
    this.checks = checks;
    this.policies = policies;
    this.policy = policy;
  }

  @Override
  public EkycCheck check(UUID checkId) {
    return unitOfWork
        .execute(() -> checks.find(checkId))
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  @Override
  public void register() {
    boolean same = unitOfWork.execute(() -> policies.register(policy));
    if (!same) {
      throw new IllegalStateException(
          "eKYC policy " + policy.version() + " is known with other content");
    }
  }
}
