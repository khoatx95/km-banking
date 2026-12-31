package com.kbi.document.application.service;

import com.kbi.document.application.port.in.ReadTermsUseCase;
import com.kbi.document.application.port.in.RegisterPolicyUseCase;
import com.kbi.document.application.port.out.Policies;
import com.kbi.document.application.port.out.TermsCatalog;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import com.kbi.document.domain.Terms;

/**
 * The approved versions of the terms: records each one, refuses a known version with other words,
 * and gives the text of one.
 */
public class PolicyService implements RegisterPolicyUseCase, ReadTermsUseCase {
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

  @Override
  public Terms terms(String version) {
    return terms.version(version).orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }
}
