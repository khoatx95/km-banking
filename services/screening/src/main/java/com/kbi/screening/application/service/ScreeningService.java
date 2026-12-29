package com.kbi.screening.application.service;

import com.kbi.screening.application.port.in.CheckDetailsUseCase;
import com.kbi.screening.application.port.in.RegisterPolicyUseCase;
import com.kbi.screening.application.port.out.Policies;
import com.kbi.screening.application.port.out.Screenings;
import com.kbi.screening.application.port.out.UnitOfWork;
import com.kbi.screening.domain.Refusal;
import com.kbi.screening.domain.RefusedException;
import com.kbi.screening.domain.Screening;
import com.kbi.screening.domain.ScreeningPolicy;
import java.util.UUID;

/** The stored screenings and the policy that they are made with. */
public class ScreeningService implements CheckDetailsUseCase, RegisterPolicyUseCase {
  private final UnitOfWork unitOfWork;
  private final Screenings screenings;
  private final Policies policies;
  private final ScreeningPolicy policy;

  /** Creates the screening service from its collaborators. */
  public ScreeningService(
      UnitOfWork unitOfWork, Screenings screenings, Policies policies, ScreeningPolicy policy) {
    this.unitOfWork = unitOfWork;
    this.screenings = screenings;
    this.policies = policies;
    this.policy = policy;
  }

  @Override
  public Screening check(UUID checkId) {
    return unitOfWork
        .execute(() -> screenings.find(checkId))
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  @Override
  public void register() {
    boolean same = unitOfWork.execute(() -> policies.register(policy));
    if (!same) {
      throw new IllegalStateException(
          "screening policy " + policy.version() + " is known with other content");
    }
  }
}
