package com.kbi.document.application.service;

import com.kbi.document.application.port.in.RegisterPolicyUseCase;
import com.kbi.document.application.port.out.Policies;
import com.kbi.document.application.port.out.TermsCatalog;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.Terms;

/** Records each version of the terms, and refuses a known version with other words. */
public class PolicyService implements RegisterPolicyUseCase {
  private final UnitOfWork unitOfWork;
  private final Policies policies;
  private final TermsCatalog terms;

  /** Creates the policy service from its collaborators. */
  public PolicyService(UnitOfWork unitOfWork, Policies policies, TermsCatalog terms) {
    this.unitOfWork = unitOfWork;
    this.policies = policies;
    this.terms = terms;
  }

  @Override
  public void register() {
    for (Terms version : terms.all()) {
      if (!unitOfWork.execute(() -> policies.register(version))) {
        throw new IllegalStateException(
            "the terms " + version.version() + " are known with other words");
      }
    }
  }
}
